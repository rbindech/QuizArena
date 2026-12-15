package quizarena.tools;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import quizarena.client.ServerConnection;
import quizarena.common.Message;
import quizarena.common.Protocol;

/**
 * Headless load / distributed test tool. Starts N bot clients (possibly on another
 * machine than the server), logs them in, makes each bot chat once per second in the
 * lobby and measures the round-trip latency of its own messages.
 * <pre>
 *   java -jar QuizArena.jar loadtest [host] [port] [clients] [seconds]
 * </pre>
 */
public final class LoadTest {

    private LoadTest() {
    }

    /** Result of one run, also used by the automated tests. */
    public static final class Result {
        public int clients;
        public int connected;
        public long sent;
        public long echoed;
        public long received;
        public int errors;
        public double avgMs;
        public double p95Ms;
        public double maxMs;

        @Override
        public String toString() {
            return String.format("clients=%d connected=%d sent=%d echoed=%d receivedTotal=%d errors=%d "
                    + "latency avg=%.2f ms p95=%.2f ms max=%.2f ms", clients, connected, sent, echoed,
                    received, errors, avgMs, p95Ms, maxMs);
        }
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : Protocol.DEFAULT_PORT;
        int clients = args.length > 2 ? Integer.parseInt(args[2]) : 20;
        int seconds = args.length > 3 ? Integer.parseInt(args[3]) : 10;
        System.out.println("Load test: " + clients + " bots against " + host + ":" + port + " for " + seconds + " s");
        Result r = run(host, port, clients, seconds * 1000L, 1000);
        System.out.println(r);
    }

    public static Result run(String host, int port, int clients, long durationMillis, long chatIntervalMillis) {
        String runId = String.format("%05d", new Random().nextInt(100000));
        ConcurrentLinkedQueue<Double> latencies = new ConcurrentLinkedQueue<>();
        AtomicInteger errors = new AtomicInteger();
        AtomicInteger connected = new AtomicInteger();
        AtomicLong sent = new AtomicLong();
        AtomicLong received = new AtomicLong();
        List<ServerConnection> conns = new ArrayList<>();
        CountDownLatch loggedIn = new CountDownLatch(clients);

        for (int i = 0; i < clients; i++) {
            String name = "bot" + runId + String.format("%03d", i);
            ServerConnection c = new ServerConnection(20_000);
            c.setListener(new ServerConnection.Listener() {
                @Override
                public void onMessage(Message m) {
                    received.incrementAndGet();
                    if (m.is(Protocol.OK) && Protocol.REGISTER.equals(m.arg(0))) {
                        c.send(Protocol.LOGIN, name, "botpass");
                    } else if (m.is(Protocol.OK) && Protocol.LOGIN.equals(m.arg(0))) {
                        connected.incrementAndGet();
                        loggedIn.countDown();
                    } else if (m.is(Protocol.CHAT_MSG) && name.equals(m.arg(1)) && m.arg(2).startsWith("t=")) {
                        long t0 = Long.parseLong(m.arg(2).substring(2));
                        latencies.add((System.nanoTime() - t0) / 1e6);
                    } else if (m.is(Protocol.ERROR)) {
                        errors.incrementAndGet();
                        if (Protocol.E_USER_EXISTS.equals(m.arg(0))) {
                            c.send(Protocol.LOGIN, name, "botpass");
                        }
                    }
                }

                @Override
                public void onDisconnected(String reason) {
                    errors.incrementAndGet();
                }
            });
            try {
                c.connect(host, port, 5000);
                c.send(Protocol.HELLO, Protocol.VERSION);
                c.send(Protocol.REGISTER, name, "botpass");
                conns.add(c);
            } catch (java.io.IOException e) {
                errors.incrementAndGet();
                loggedIn.countDown();
            }
        }
        try {
            loggedIn.await(30, TimeUnit.SECONDS);
            long end = System.currentTimeMillis() + durationMillis;
            while (System.currentTimeMillis() < end) {
                for (ServerConnection c : conns) {
                    if (c.send(Protocol.CHAT, "t=" + System.nanoTime())) {
                        sent.incrementAndGet();
                    }
                }
                Thread.sleep(chatIntervalMillis);
            }
            Thread.sleep(1000); // let the last echoes arrive
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        for (ServerConnection c : conns) {
            c.close();
        }

        Result r = new Result();
        r.clients = clients;
        r.connected = connected.get();
        r.sent = sent.get();
        r.received = received.get();
        r.errors = errors.get();
        List<Double> l = new ArrayList<>(latencies);
        Collections.sort(l);
        r.echoed = l.size();
        if (!l.isEmpty()) {
            double sum = 0;
            for (double d : l) {
                sum += d;
            }
            r.avgMs = sum / l.size();
            r.p95Ms = l.get((int) Math.min(l.size() - 1, Math.floor(l.size() * 0.95)));
            r.maxMs = l.get(l.size() - 1);
        }
        return r;
    }
}
