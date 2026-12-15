package quizarena.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import quizarena.common.Message;
import quizarena.common.Protocol;
import quizarena.common.Question;
import quizarena.common.Validation;
import quizarena.server.db.PasswordHasher;
import quizarena.server.db.Repositories.ChatLine;
import quizarena.server.db.Repositories.Credentials;
import quizarena.server.db.Repositories.LeaderboardEntry;

/**
 * One thread per connected client. Reads protocol lines, executes the command
 * and answers. Detects a dead client when the socket fails, when the stream ends,
 * or (through {@link QuizServer}'s heartbeat) when nothing arrives for too long.
 */
public final class ClientHandler implements Runnable, ClientEndpoint {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_LINE = 4096;

    private final QuizServer server;
    private final Socket socket;
    private final BufferedReader in;
    private final PrintWriter out;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final String remote;

    private volatile String username;
    private volatile Room room;
    private volatile long lastSeen;

    public ClientHandler(QuizServer server, Socket socket) throws IOException {
        this.server = server;
        this.socket = socket;
        this.remote = socket.getRemoteSocketAddress().toString();
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), false);
        this.lastSeen = System.currentTimeMillis();
    }

    @Override
    public void run() {
        String reason = "connection closed by client";
        try {
            String line;
            while (!closed.get() && (line = in.readLine()) != null) {
                lastSeen = System.currentTimeMillis();
                if (line.length() > MAX_LINE) {
                    sendError(Protocol.E_BAD_REQUEST, "Line too long");
                    continue;
                }
                if (line.isEmpty()) {
                    continue;
                }
                try {
                    handle(Protocol.decode(line));
                } catch (RuntimeException e) { // a bug or DB failure must not kill the connection
                    server.log("Error handling '" + line + "' from " + who() + ": " + e);
                    sendError(Protocol.E_SERVER, "Internal server error");
                }
            }
        } catch (IOException e) {
            reason = "connection lost (" + e.getMessage() + ")";
        } finally {
            disconnect(reason);
        }
    }

    // ------------------------------------------------------------------ dispatch
    private void handle(Message m) {
        switch (m.command()) {
            case Protocol.HELLO:
                onHello(m);
                break;
            case Protocol.REGISTER:
                onRegister(m);
                break;
            case Protocol.LOGIN:
                onLogin(m);
                break;
            case Protocol.PING:
                send(Protocol.encode(Protocol.PONG));
                break;
            case Protocol.PONG:
                break; // lastSeen already updated
            case Protocol.QUIT:
                send(Protocol.encode(Protocol.BYE));
                disconnect("client quit");
                break;
            default:
                if (username == null) {
                    sendError(Protocol.E_NOT_LOGGED_IN, "Please log in first");
                    return;
                }
                handleLoggedIn(m);
        }
    }

    private void handleLoggedIn(Message m) {
        switch (m.command()) {
            case Protocol.CHAT:
                onChat(m);
                break;
            case Protocol.LIST_ROOMS:
                send(Protocol.encode(Protocol.ROOMS, server.rooms().summaries()));
                break;
            case Protocol.CREATE_ROOM:
                onCreateRoom(m);
                break;
            case Protocol.JOIN_ROOM:
                onJoinRoom(m);
                break;
            case Protocol.LEAVE_ROOM:
                if (room != null && !room.isLobby()) {
                    moveTo(server.rooms().lobby());
                }
                break;
            case Protocol.START_GAME:
                onStartGame();
                break;
            case Protocol.ANSWER:
                onAnswer(m);
                break;
            case Protocol.LEADERBOARD:
                onLeaderboard();
                break;
            default:
                sendError(Protocol.E_BAD_REQUEST, "Unknown command: " + m.command());
        }
    }

    // ------------------------------------------------------------------ commands
    private void onHello(Message m) {
        String clientVersion = m.arg(0);
        String major = clientVersion.contains(".") ? clientVersion.substring(0, clientVersion.indexOf('.')) : clientVersion;
        String ourMajor = Protocol.VERSION.substring(0, Protocol.VERSION.indexOf('.'));
        if (!major.equals(ourMajor)) {
            sendError(Protocol.E_VERSION, "Server speaks protocol " + Protocol.VERSION);
            return;
        }
        send(Protocol.encode(Protocol.WELCOME, Protocol.VERSION, server.config().serverName));
    }

    private void onRegister(Message m) {
        String user = m.arg(0).trim();
        String pass = m.arg(1);
        if (!Validation.isValidUsername(user)) {
            sendError(Protocol.E_INVALID_INPUT, "Username must be 3-16 letters, digits or _");
            return;
        }
        if (!Validation.isValidPassword(pass)) {
            sendError(Protocol.E_INVALID_INPUT, "Password must be 4-64 characters");
            return;
        }
        String salt = PasswordHasher.newSalt();
        if (server.users().register(user, PasswordHasher.hash(pass, salt), salt)) {
            server.log("New account registered: " + user);
            send(Protocol.encode(Protocol.OK, Protocol.REGISTER, "Account created, you can log in"));
        } else {
            sendError(Protocol.E_USER_EXISTS, "This username is already taken");
        }
    }

    private void onLogin(Message m) {
        if (username != null) {
            sendError(Protocol.E_ALREADY_LOGGED_IN, "Already logged in as " + username);
            return;
        }
        String user = m.arg(0).trim().toLowerCase();
        String pass = m.arg(1);
        Optional<Credentials> cred = Validation.isValidUsername(user) ? server.users().find(user) : Optional.empty();
        if (!cred.isPresent() || !PasswordHasher.verify(pass, cred.get().salt, cred.get().hash)) {
            sendError(Protocol.E_INVALID_CREDENTIALS, "Wrong username or password");
            return;
        }
        if (!server.markOnline(user, this)) {
            sendError(Protocol.E_ALREADY_ONLINE, "This account is already connected elsewhere");
            return;
        }
        username = user;
        server.log(user + " logged in from " + remote);
        send(Protocol.encode(Protocol.OK, Protocol.LOGIN, user));
        moveTo(server.rooms().lobby());
        server.broadcastUsers();
    }

    private void onChat(Message m) {
        String text = m.arg(0);
        if (!Validation.isValidChat(text)) {
            sendError(Protocol.E_INVALID_INPUT, "Message must be 1-" + Validation.MAX_CHAT + " characters");
            return;
        }
        Room r = room;
        if (r == null) {
            return;
        }
        String time = LocalTime.now().format(TIME);
        r.broadcast(Protocol.encode(Protocol.CHAT_MSG, r.getName(), username, text, time));
        try {
            server.chat().save(r.getName(), username, text, time);
        } catch (RuntimeException e) {
            server.log("Chat not stored: " + e.getMessage()); // chat keeps working without the DB
        }
    }

    private void onCreateRoom(Message m) {
        String name = m.arg(0).trim();
        if (!Validation.isValidRoomName(name)) {
            sendError(Protocol.E_INVALID_INPUT, "Room name: 1-20 letters, digits, space, _ or -");
            return;
        }
        Room r = server.rooms().create(name, this); // we are already a member and the host
        server.log(username + " created room #" + r.getId() + " '" + name + "'");
        send(Protocol.encode(Protocol.OK, Protocol.CREATE_ROOM, r.getId()));
        completeMove(r);
    }

    private void onJoinRoom(Message m) {
        int id = m.argInt(0, -1);
        Room target = server.rooms().get(id);
        if (target == null) {
            sendError(Protocol.E_NO_SUCH_ROOM, "Room " + m.arg(0) + " does not exist");
            return;
        }
        if (target == room) {
            return;
        }
        moveTo(target);
    }

    private void onStartGame() {
        Room r = room;
        if (r == null || r.isLobby()) {
            sendError(Protocol.E_BAD_REQUEST, "Create or join a game room first");
            return;
        }
        if (!username.equals(r.getHost())) {
            sendError(Protocol.E_NOT_HOST, "Only the host (" + r.getHost() + ") can start the game");
            return;
        }
        synchronized (r) {
            if (r.isPlaying()) {
                sendError(Protocol.E_GAME_RUNNING, "A game is already running");
                return;
            }
            List<Question> qs = server.questions().randomQuestions(server.config().questionsPerGame);
            if (qs.isEmpty()) {
                sendError(Protocol.E_SERVER, "The question bank is empty");
                return;
            }
            GameSession game = new GameSession(r, qs, server.scores(), server.scheduler(),
                    server.config().questionMillis, server.config().pauseMillis, System::currentTimeMillis,
                    () -> {
                        r.broadcast(r.stateLine());
                        server.broadcastRooms();
                    }, server::log);
            r.setGame(game);
            game.start();
        }
        r.broadcast(r.stateLine());
        server.broadcastRooms();
    }

    private void onAnswer(Message m) {
        Room r = room;
        GameSession g = r == null ? null : r.getGame();
        int index = m.argInt(0, -1);
        boolean accepted = g != null
                && g.submitAnswer(username, index, m.arg(1), () -> send(Protocol.encode(Protocol.ANSWER_ACK, index)));
        if (!accepted) {
            sendError(Protocol.E_INVALID_INPUT, "Answer not accepted (too late or already answered)");
        }
    }

    private void onLeaderboard() {
        List<LeaderboardEntry> top = server.scores().leaderboard(10);
        Object[] args = new Object[top.size()];
        for (int i = 0; i < top.size(); i++) {
            LeaderboardEntry e = top.get(i);
            args[i] = e.username + ":" + e.totalScore + ":" + e.gamesPlayed + ":" + e.bestScore;
        }
        send(Protocol.encode(Protocol.LEADERBOARD_DATA, args));
    }

    // ------------------------------------------------------------------ rooms
    /** Leaves the current room (if any) and enters {@code target}. */
    private void moveTo(Room target) {
        Room.JoinResult res = target.tryAdd(this);
        if (res == Room.JoinResult.FULL) {
            sendError(Protocol.E_ROOM_FULL, "Room '" + target.getName() + "' is full");
            return;
        }
        if (res == Room.JoinResult.GAME_RUNNING) {
            sendError(Protocol.E_GAME_RUNNING, "A game is running in '" + target.getName() + "', wait for it to finish");
            return;
        }
        completeMove(target);
    }

    /** Called once we are a member of {@code target}: leave the old room and announce ourselves. */
    private void completeMove(Room target) {
        Room old = room;
        room = target;
        if (old != null) {
            leave(old);
        }
        target.broadcast(Protocol.encode(Protocol.SYSTEM, username + " joined " + target.getName()));
        target.broadcast(target.stateLine());
        sendHistory(target);
        server.broadcastRooms();
    }

    private void leave(Room old) {
        old.remove(this);
        GameSession g = old.getGame();
        if (g != null) {
            g.playerLeft(username);
        }
        old.broadcast(Protocol.encode(Protocol.SYSTEM, username + " left " + old.getName()));
        old.broadcast(old.stateLine());
        server.rooms().removeIfEmpty(old);
    }

    private void sendHistory(Room r) {
        try {
            for (ChatLine l : server.chat().recent(r.getName(), server.config().chatHistoryLines)) {
                send(Protocol.encode(Protocol.CHAT_MSG, l.room, l.username, l.text, l.time));
            }
        } catch (RuntimeException e) {
            server.log("Chat history unavailable: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ connection
    @Override
    public String getUsername() {
        return username;
    }

    public long getLastSeen() {
        return lastSeen;
    }

    public String who() {
        return username != null ? username : remote;
    }

    @Override
    public void send(String line) {
        synchronized (out) {
            out.print(line);
            out.print('\n');
            out.flush();
        }
    }

    private void sendError(String code, String text) {
        send(Protocol.encode(Protocol.ERROR, code, text));
    }

    /** Idempotent: cleans up rooms, online list and the socket exactly once. */
    public void disconnect(String reason) {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        Room r = room;
        room = null;
        if (r != null && username != null) {
            leave(r);
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // already closed
        }
        server.onDisconnected(this, reason);
    }

    public boolean isClosed() {
        return closed.get();
    }
}
