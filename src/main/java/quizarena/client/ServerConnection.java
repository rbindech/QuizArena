package quizarena.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import quizarena.common.Message;
import quizarena.common.Protocol;

/**
 * Client side of the socket connection, independent of the GUI.
 *
 * <ul>
 *   <li>a reader thread decodes every line and forwards it to the {@link Listener};</li>
 *   <li>PING from the server is answered automatically with PONG;</li>
 *   <li>a watchdog declares the server down if nothing arrives for {@code serverTimeoutMillis}
 *       (the server pings every 5 s, so silence means it crashed or the network is cut).</li>
 * </ul>
 */
public final class ServerConnection {

    /** Receives messages and the (single) disconnect notification. Called on the reader thread. */
    public interface Listener {
        void onMessage(Message m);

        void onDisconnected(String reason);
    }

    private final long serverTimeoutMillis;
    private final AtomicBoolean down = new AtomicBoolean(false);
    private volatile Listener listener;
    private volatile long lastActivity;
    private volatile boolean userClosed;
    private Socket socket;
    private PrintWriter out;
    private ScheduledExecutorService watchdog;
    private String host;
    private int port;

    public ServerConnection(long serverTimeoutMillis) {
        this.serverTimeoutMillis = serverTimeoutMillis;
    }

    public ServerConnection() {
        this(15_000);
    }

    /**
     * Opens the TCP connection.
     * @throws IOException with a user-friendly message if the server is unreachable.
     */
    public void connect(String host, int port, int connectTimeoutMillis) throws IOException {
        this.host = host;
        this.port = port;
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), connectTimeoutMillis);
        } catch (java.net.ConnectException e) {
            closeQuietly(s);
            throw new IOException("Cannot reach the server at " + host + ":" + port
                    + " - is it running? (" + e.getMessage() + ")", e);
        } catch (java.net.SocketTimeoutException e) {
            closeQuietly(s);
            throw new IOException("Connection to " + host + ":" + port + " timed out", e);
        } catch (java.net.UnknownHostException e) {
            closeQuietly(s);
            throw new IOException("Unknown host: " + host, e);
        }
        s.setTcpNoDelay(true);
        socket = s;
        out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), false);
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        lastActivity = System.currentTimeMillis();

        Thread reader = new Thread(() -> readLoop(in), "server-reader");
        reader.setDaemon(true);
        reader.start();

        watchdog = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "server-watchdog");
            t.setDaemon(true);
            return t;
        });
        long period = Math.max(100, Math.min(1000, serverTimeoutMillis / 4));
        watchdog.scheduleAtFixedRate(() -> {
            long silent = System.currentTimeMillis() - lastActivity;
            if (silent > serverTimeoutMillis) {
                fireDown("The server is not responding (no data for " + silent / 1000 + " s)");
            }
        }, period, period, TimeUnit.MILLISECONDS);
    }

    private void readLoop(BufferedReader in) {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                lastActivity = System.currentTimeMillis();
                if (line.isEmpty()) {
                    continue;
                }
                Message m = Protocol.decode(line);
                if (m.is(Protocol.PING)) {
                    send(Protocol.PONG);
                    continue;
                }
                Listener l = listener;
                if (l != null) {
                    l.onMessage(m);
                }
                if (m.is(Protocol.SERVER_SHUTDOWN)) {
                    fireDown("The server was shut down");
                    return;
                }
            }
            fireDown("The server closed the connection");
        } catch (IOException e) {
            fireDown("Connection to the server lost (" + e.getMessage() + ")");
        }
    }

    /** Notifies the listener exactly once, unless the user closed the connection himself. */
    private void fireDown(String reason) {
        if (!down.compareAndSet(false, true)) {
            return;
        }
        shutdownResources();
        Listener l = listener;
        if (!userClosed && l != null) {
            l.onDisconnected(reason);
        }
    }

    /** @return false if the connection is already closed. */
    public boolean send(String command, Object... args) {
        PrintWriter w = out;
        if (w == null || down.get()) {
            return false;
        }
        synchronized (w) {
            w.print(Protocol.encode(command, args));
            w.print('\n');
            w.flush();
            return !w.checkError();
        }
    }

    /** User-initiated close: says goodbye and does not trigger onDisconnected. */
    public void close() {
        userClosed = true;
        send(Protocol.QUIT);
        fireDown("closed by user");
    }

    private void shutdownResources() {
        if (watchdog != null) {
            watchdog.shutdownNow();
        }
        closeQuietly(socket);
    }

    private static void closeQuietly(Socket s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // nothing to do
            }
        }
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public boolean isConnected() {
        return socket != null && !down.get();
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }
}
