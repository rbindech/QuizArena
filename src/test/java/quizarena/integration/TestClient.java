package quizarena.integration;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import quizarena.common.Message;
import quizarena.common.Protocol;

/**
 * Raw-socket test driver that speaks the protocol directly (no GUI).
 * This is the "client stub" used by the server team to test the server interface.
 */
public final class TestClient implements Closeable {

    private final Socket socket;
    private final PrintWriter out;
    private final BlockingQueue<Message> inbox = new LinkedBlockingQueue<>();
    public final List<Message> all = new CopyOnWriteArrayList<>();
    private final CountDownLatch closedByServer = new CountDownLatch(1);
    private volatile boolean autoPong = true;

    public TestClient(int port) throws IOException {
        socket = new Socket("localhost", port);
        out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
        BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        Thread t = new Thread(() -> {
            try {
                String line;
                while ((line = in.readLine()) != null) {
                    Message m = Protocol.decode(line);
                    if (m.is(Protocol.PING)) {
                        if (autoPong) {
                            send(Protocol.PONG);
                        }
                        continue;
                    }
                    all.add(m);
                    inbox.add(m);
                }
            } catch (IOException ignored) {
                // socket closed
            }
            closedByServer.countDown();
        }, "test-client-reader");
        t.setDaemon(true);
        t.start();
    }

    public void setAutoPong(boolean on) {
        autoPong = on;
    }

    public synchronized void send(String cmd, Object... args) {
        out.print(Protocol.encode(cmd, args) + "\n");
        out.flush();
    }

    public void sendRaw(String line) {
        out.print(line + "\n");
        out.flush();
    }

    /** Waits for the next message matching the predicate, skipping others. */
    public Message expect(Predicate<Message> p, long timeoutMillis, String what) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMillis;
        while (true) {
            long left = end - System.currentTimeMillis();
            if (left <= 0) {
                if (Boolean.getBoolean("quizarena.dumpThreads")) {
                    for (java.util.Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
                        System.err.println("THREAD " + e.getKey().getName() + " " + e.getKey().getState());
                        for (StackTraceElement el : e.getValue()) {
                            System.err.println("    at " + el);
                        }
                    }
                }
                throw new AssertionError("Timed out waiting for " + what + "; received: " + all);
            }
            Message m = inbox.poll(left, TimeUnit.MILLISECONDS);
            if (m != null && p.test(m)) {
                return m;
            }
        }
    }

    public Message expect(String command) throws InterruptedException {
        return expect(m -> m.is(command), 3000, command);
    }

    public Message expectOk(String forCommand) throws InterruptedException {
        return expect(m -> m.is(Protocol.OK) && forCommand.equals(m.arg(0)), 3000, "OK|" + forCommand);
    }

    public Message expectError(String code) throws InterruptedException {
        return expect(m -> m.is(Protocol.ERROR) && code.equals(m.arg(0)), 3000, "ERROR|" + code);
    }

    /** HELLO + REGISTER + LOGIN. */
    public TestClient login(String user, String pass) throws InterruptedException {
        send(Protocol.HELLO, Protocol.VERSION);
        expect(Protocol.WELCOME);
        send(Protocol.REGISTER, user, pass);
        expect(m -> m.is(Protocol.OK) || m.is(Protocol.ERROR), 3000, "register reply");
        send(Protocol.LOGIN, user, pass);
        expectOk(Protocol.LOGIN);
        // OK|LOGIN is sent before the server puts us into the lobby: wait until we are really in it
        expect(m -> m.is(Protocol.ROOM_STATE) && "0".equals(m.arg(0)) && m.arg(4).contains(user.toLowerCase()),
                3000, "lobby ROOM_STATE");
        return this;
    }

    public void drain() {
        inbox.clear();
    }

    public boolean awaitClosedByServer(long millis) throws InterruptedException {
        return closedByServer.await(millis, TimeUnit.MILLISECONDS);
    }

    /** Simulates a crash: the socket is closed without sending QUIT. */
    public void crash() throws IOException {
        socket.close();
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
