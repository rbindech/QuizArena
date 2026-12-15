package quizarena.server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import quizarena.common.Protocol;
import quizarena.server.db.Repositories.ChatRepository;
import quizarena.server.db.Repositories.QuestionRepository;
import quizarena.server.db.Repositories.ScoreRepository;
import quizarena.server.db.Repositories.UserRepository;

/**
 * Multithreaded TCP server: one accept thread, one worker thread per client
 * (cached thread pool) and a scheduler for game timers and heartbeats.
 */
public final class QuizServer {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final ServerConfig config;
    private final UserRepository users;
    private final QuestionRepository questions;
    private final ScoreRepository scores;
    private final ChatRepository chat;
    private final RoomManager rooms;

    private final Set<ClientHandler> connections = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, ClientHandler> online = new ConcurrentHashMap<>();
    private final List<ServerEventListener> listeners = new CopyOnWriteArrayList<>();

    private ServerSocket serverSocket;
    private ExecutorService workers;
    private ScheduledExecutorService scheduler;
    private Thread acceptThread;
    private volatile boolean running;
    private volatile boolean consoleLog = true;

    public QuizServer(ServerConfig config, UserRepository users, QuestionRepository questions,
                      ScoreRepository scores, ChatRepository chat) {
        this.config = config;
        this.users = users;
        this.questions = questions;
        this.scores = scores;
        this.chat = chat;
        this.rooms = new RoomManager(config.maxPlayersPerRoom);
    }

    /** Binds the port and starts accepting clients. Port 0 picks a free port (tests). */
    public synchronized void start() throws IOException {
        if (running) {
            return;
        }
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new java.net.InetSocketAddress(config.port));
        workers = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "client-worker");
            t.setDaemon(true);
            return t;
        });
        scheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "server-scheduler");
            t.setDaemon(true);
            return t;
        });
        running = true;
        acceptThread = new Thread(this::acceptLoop, "accept-loop");
        acceptThread.setDaemon(false); // keeps the JVM alive in console (--nogui) mode
        acceptThread.start();
        scheduler.scheduleAtFixedRate(this::heartbeat, config.heartbeatIntervalMillis,
                config.heartbeatIntervalMillis, TimeUnit.MILLISECONDS);
        log("Server started on port " + getPort() + " (" + questions.count() + " questions in DB)");
        fireClientsChanged();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = serverSocket.accept();
                s.setTcpNoDelay(true);
                if (connections.size() >= config.maxConnections) {
                    s.getOutputStream().write((Protocol.encode(Protocol.ERROR, Protocol.E_SERVER, "Server full") + "\n").getBytes());
                    s.close();
                    continue;
                }
                ClientHandler h = new ClientHandler(this, s);
                connections.add(h);
                log("Connection from " + s.getRemoteSocketAddress() + " (" + connections.size() + " open)");
                fireClientsChanged();
                workers.execute(h);
            } catch (SocketException e) {
                if (running) {
                    log("Accept error: " + e.getMessage());
                }
            } catch (IOException e) {
                log("Accept error: " + e.getMessage());
            }
        }
    }

    /** Sends PING to everybody and drops clients that stayed silent for too long. */
    private void heartbeat() {
        long now = System.currentTimeMillis();
        String ping = Protocol.encode(Protocol.PING);
        for (ClientHandler h : connections) {
            if (now - h.getLastSeen() > config.clientTimeoutMillis) {
                log("Client " + h.who() + " is not responding -> disconnecting");
                h.disconnect("heartbeat timeout (client down)");
            } else {
                h.send(ping);
            }
        }
    }

    /** Stops the server; every client receives SERVER_SHUTDOWN before its socket is closed. */
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        log("Server shutting down");
        for (Room r : rooms.all()) {
            GameSession g = r.getGame();
            if (g != null) {
                g.cancel();
            }
        }
        String bye = Protocol.encode(Protocol.SERVER_SHUTDOWN, "The server is shutting down");
        for (ClientHandler h : connections) {
            h.send(bye);
            h.disconnect("server shutdown");
        }
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // nothing to do
        }
        scheduler.shutdownNow();
        workers.shutdownNow();
    }

    // ------------------------------------------------------------ callbacks
    boolean markOnline(String user, ClientHandler h) {
        boolean ok = online.putIfAbsent(user, h) == null;
        if (ok) {
            fireClientsChanged();
        }
        return ok;
    }

    void onDisconnected(ClientHandler h, String reason) {
        connections.remove(h);
        String u = h.getUsername();
        if (u != null && online.remove(u, h)) {
            broadcastUsers();
        }
        log("Disconnected " + h.who() + ": " + reason);
        fireClientsChanged();
    }

    /** USERS|... to every logged-in client. */
    public void broadcastUsers() {
        String line = Protocol.encode(Protocol.USERS, getOnlineUsers().toArray());
        for (ClientHandler h : online.values()) {
            h.send(line);
        }
    }

    /** ROOMS|... to every logged-in client so room lists stay live. */
    public void broadcastRooms() {
        String line = Protocol.encode(Protocol.ROOMS, rooms.summaries());
        for (ClientHandler h : online.values()) {
            h.send(line);
        }
    }

    // ------------------------------------------------------------ logging / observers
    public void log(String msg) {
        String line = "[" + LocalTime.now().format(TIME) + "] " + msg;
        if (consoleLog) {
            System.out.println(line);
        }
        for (ServerEventListener l : listeners) {
            l.onLog(line);
        }
    }

    private void fireClientsChanged() {
        List<String> users = getOnlineUsers();
        for (ServerEventListener l : listeners) {
            l.onClientsChanged(users, connections.size());
        }
    }

    public void addListener(ServerEventListener l) {
        listeners.add(l);
    }

    public void setConsoleLog(boolean on) {
        consoleLog = on;
    }

    // ------------------------------------------------------------ getters
    public int getPort() {
        return serverSocket == null ? config.port : serverSocket.getLocalPort();
    }

    public boolean isRunning() {
        return running;
    }

    public List<String> getOnlineUsers() {
        List<String> l = new ArrayList<>(online.keySet());
        Collections.sort(l);
        return l;
    }

    public int getConnectionCount() {
        return connections.size();
    }

    ServerConfig config() {
        return config;
    }

    RoomManager rooms() {
        return rooms;
    }

    UserRepository users() {
        return users;
    }

    QuestionRepository questions() {
        return questions;
    }

    ScoreRepository scores() {
        return scores;
    }

    ChatRepository chat() {
        return chat;
    }

    ScheduledExecutorService scheduler() {
        return scheduler;
    }
}
