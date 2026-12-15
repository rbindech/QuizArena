package quizarena.integration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import quizarena.client.ServerConnection;
import quizarena.common.Message;
import quizarena.common.Protocol;
import quizarena.server.QuizServer;
import quizarena.server.ServerConfig;
import quizarena.server.StubRepositories;

/** "Server down -> client knows" and "client down -> server knows", plus exception handling. */
public class FailureDetectionTest {

    private StubRepositories repo;
    private QuizServer server;
    private int port;

    @Before
    public void setUp() throws Exception {
        repo = new StubRepositories(5);
        ServerConfig cfg = new ServerConfig().port(0);
        cfg.heartbeatIntervalMillis = 200;
        cfg.clientTimeoutMillis = 800;
        server = new QuizServer(cfg, repo, repo, repo, repo);
        server.setConsoleLog(false);
        server.start();
        port = server.getPort();
    }

    @After
    public void tearDown() {
        server.stop();
    }

    /** Listener that records the disconnect reason. */
    private static final class Recorder implements ServerConnection.Listener {
        final CountDownLatch down = new CountDownLatch(1);
        final CountDownLatch loggedIn = new CountDownLatch(1);
        final AtomicReference<String> reason = new AtomicReference<>();

        @Override
        public void onMessage(Message m) {
            if (m.is(Protocol.OK) && Protocol.LOGIN.equals(m.arg(0))) {
                loggedIn.countDown();
            }
        }

        @Override
        public void onDisconnected(String r) {
            reason.set(r);
            down.countDown();
        }
    }

    // ------------------------------------------------------------- server down
    @Test
    public void clientIsToldWhenServerShutsDown() throws Exception {
        try (TestClient helper = new TestClient(port)) {
            helper.send(Protocol.REGISTER, "eve", "pw1234");
            helper.expectOk(Protocol.REGISTER);
        }
        Recorder rec = new Recorder();
        ServerConnection c = new ServerConnection(5000);
        c.setListener(rec);
        c.connect("localhost", port, 2000);
        c.send(Protocol.LOGIN, "eve", "pw1234");
        assertTrue(rec.loggedIn.await(3, TimeUnit.SECONDS));

        server.stop();
        assertTrue("client must notice the shutdown", rec.down.await(3, TimeUnit.SECONDS));
        assertTrue(rec.reason.get(), rec.reason.get().contains("shut down"));
        assertFalse(c.isConnected());
        assertFalse("sending after disconnect fails cleanly", c.send(Protocol.CHAT, "hello?"));
    }

    @Test
    public void clientWatchdogDetectsAFrozenServer() throws Exception {
        // a "server" that accepts the connection and then never sends anything (crashed/frozen)
        try (ServerSocket frozen = new ServerSocket(0)) {
            Thread t = new Thread(() -> {
                try {
                    Socket s = frozen.accept();
                    Thread.sleep(10_000);
                    s.close();
                } catch (Exception ignored) {
                    // test finished
                }
            });
            t.setDaemon(true);
            t.start();
            Recorder rec = new Recorder();
            ServerConnection c = new ServerConnection(800);
            c.setListener(rec);
            c.connect("localhost", frozen.getLocalPort(), 2000);
            assertTrue("watchdog must fire", rec.down.await(4, TimeUnit.SECONDS));
            assertTrue(rec.reason.get(), rec.reason.get().contains("not responding"));
        }
    }

    @Test
    public void connectingToAStoppedServerGivesAClearError() throws Exception {
        int freePort;
        try (ServerSocket s = new ServerSocket(0)) {
            freePort = s.getLocalPort();
        }
        ServerConnection c = new ServerConnection();
        try {
            c.connect("localhost", freePort, 2000);
            fail("connection should be refused");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith("Cannot reach the server"));
        }
        assertFalse(c.isConnected());
    }

    // ------------------------------------------------------------- client down
    @Test
    public void serverNoticesACrashedClient() throws Exception {
        try (TestClient a = new TestClient(port).login("alice", "pw1234")) {
            TestClient b = new TestClient(port).login("bob", "pw1234");
            a.expect(m -> m.is(Protocol.USERS) && m.args().contains("bob"), 3000, "bob online");
            b.crash();
            a.expect(m -> m.is(Protocol.USERS) && !m.args().contains("bob"), 3000, "bob offline");
            assertFalse(server.getOnlineUsers().contains("bob"));
            // bob can log in again immediately afterwards
            new TestClient(port).login("bob", "pw1234").close();
        }
    }

    @Test
    public void serverDropsASilentClientAfterHeartbeatTimeout() throws Exception {
        TestClient silent = new TestClient(port).login("ghost", "pw1234");
        silent.setAutoPong(false);  // still connected, but no longer answers (frozen client)
        assertTrue("server must close the frozen client", silent.awaitClosedByServer(4000));
        long end = System.currentTimeMillis() + 2000;
        while (server.getOnlineUsers().contains("ghost") && System.currentTimeMillis() < end) {
            Thread.sleep(20);
        }
        assertFalse(server.getOnlineUsers().contains("ghost"));
        assertEquals(0, server.getConnectionCount());
    }

    @Test
    public void respondingClientIsKeptAlive() throws Exception {
        try (TestClient c = new TestClient(port).login("alive", "pw1234")) {
            Thread.sleep(1500);      // longer than the 800 ms timeout, but PONGs are sent
            assertTrue(server.getOnlineUsers().contains("alive"));
        }
    }

    // ------------------------------------------------------------- exception handling
    @Test
    public void chatSurvivesADatabaseFailure() throws Exception {
        repo.failChat = true;
        try (TestClient a = new TestClient(port).login("alice", "pw1234")) {
            a.send(Protocol.CHAT, "still works");
            Message m = a.expect(x -> x.is(Protocol.CHAT_MSG), 3000, "chat echo");
            assertEquals("still works", m.arg(2));
        }
    }
}
