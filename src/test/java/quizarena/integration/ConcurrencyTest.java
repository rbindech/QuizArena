package quizarena.integration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import quizarena.common.Message;
import quizarena.common.Protocol;
import quizarena.server.QuizServer;
import quizarena.server.ServerConfig;
import quizarena.server.StubRepositories;
import quizarena.tools.LoadTest;

/** Multithreaded tests: many clients at the same time. */
public class ConcurrencyTest {

    private QuizServer server;
    private int port;

    @Before
    public void setUp() throws Exception {
        StubRepositories repo = new StubRepositories(5);
        server = new QuizServer(new ServerConfig().port(0), repo, repo, repo, repo);
        server.setConsoleLog(false);
        server.start();
        port = server.getPort();
    }

    @After
    public void tearDown() {
        server.stop();
    }

    @Test
    public void thirtyClientsLoginAndChatAtTheSameTime() throws Exception {
        final int n = 30;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Future<TestClient>> logins = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            final String name = "user" + i;
            logins.add(pool.submit((Callable<TestClient>) () -> new TestClient(port).login(name, "pw1234")));
        }
        List<TestClient> clients = new ArrayList<>();
        for (Future<TestClient> f : logins) {
            clients.add(f.get(10, TimeUnit.SECONDS));
        }
        assertEquals(n, server.getOnlineUsers().size());

        for (TestClient c : clients) {
            c.drain();
        }
        for (int i = 0; i < n; i++) {
            final TestClient c = clients.get(i);
            final int idx = i;
            pool.submit(() -> c.send(Protocol.CHAT, "concurrent-" + idx));
        }
        // every client must receive all n messages, none lost or corrupted
        for (TestClient c : clients) {
            int got = 0;
            long end = System.currentTimeMillis() + 5000;
            while (got < n && System.currentTimeMillis() < end) {
                Message m = c.expect(x -> x.is(Protocol.CHAT_MSG) && x.arg(2).startsWith("concurrent-"),
                        end - System.currentTimeMillis(), "chat");
                assertTrue(m.arg(2).matches("concurrent-\\d+"));
                got++;
            }
            assertEquals(n, got);
        }
        for (TestClient c : clients) {
            c.close();
        }
        pool.shutdownNow();
    }

    @Test
    public void manyRoomsCreatedConcurrentlyGetUniqueIds() throws Exception {
        final int n = 20;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Future<Integer>> ids = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            final String name = "host" + i;
            ids.add(pool.submit(() -> {
                try (TestClient c = new TestClient(port).login(name, "pw1234")) {
                    c.send(Protocol.CREATE_ROOM, "room " + name);
                    return Integer.parseInt(c.expectOk(Protocol.CREATE_ROOM).arg(1));
                }
            }));
        }
        java.util.Set<Integer> unique = new java.util.HashSet<>();
        for (Future<Integer> f : ids) {
            unique.add(f.get(10, TimeUnit.SECONDS));
        }
        assertEquals(n, unique.size());
        pool.shutdownNow();
    }

    @Test
    public void loadTestToolReportsNoLostMessages() {
        LoadTest.Result r = LoadTest.run("localhost", port, 15, 2000, 250);
        assertEquals(15, r.connected);
        assertEquals(0, r.errors);
        assertTrue(r.sent > 0);
        assertEquals("every chat message must come back", r.sent, r.echoed);
    }
}
