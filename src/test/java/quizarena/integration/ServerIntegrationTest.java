package quizarena.integration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import quizarena.common.Message;
import quizarena.common.Protocol;
import quizarena.server.QuizServer;
import quizarena.server.ServerConfig;
import quizarena.server.StubRepositories;
import quizarena.server.db.Database;
import quizarena.server.db.JdbcRepositories;

/**
 * End-to-end tests over real TCP sockets: real server + real Derby database
 * (in memory); only the question bank is a stub so that the right answer is known (A).
 */
public class ServerIntegrationTest {

    private static int counter;
    private Database db;
    private QuizServer server;
    private int port;

    @Before
    public void setUp() throws Exception {
        db = new Database("jdbc:derby:memory:itest" + (counter++) + ";create=true");
        JdbcRepositories repo = new JdbcRepositories(db);
        ServerConfig cfg = new ServerConfig().port(0);
        cfg.questionsPerGame = 3;
        cfg.questionMillis = 2000;
        cfg.pauseMillis = 100;
        server = new QuizServer(cfg, repo, new StubRepositories(3), repo, repo);
        server.setConsoleLog(false);
        server.start();
        port = server.getPort();
    }

    @After
    public void tearDown() {
        server.stop();
        db.drop();
    }

    @Test
    public void handshakeAndVersionCheck() throws Exception {
        try (TestClient c = new TestClient(port)) {
            c.send(Protocol.HELLO, "1.3");
            assertEquals(Protocol.VERSION, c.expect(Protocol.WELCOME).arg(0));
            c.send(Protocol.HELLO, "2.0");
            c.expectError(Protocol.E_VERSION);
        }
    }

    @Test
    public void registerLoginAndAuthenticationErrors() throws Exception {
        try (TestClient c = new TestClient(port)) {
            c.send(Protocol.CHAT, "hi");
            c.expectError(Protocol.E_NOT_LOGGED_IN);
            c.send(Protocol.REGISTER, "x", "pw1234");
            c.expectError(Protocol.E_INVALID_INPUT);
            c.send(Protocol.REGISTER, "rida", "pw1234");
            c.expectOk(Protocol.REGISTER);
            c.send(Protocol.REGISTER, "Rida", "other");
            c.expectError(Protocol.E_USER_EXISTS);
            c.send(Protocol.LOGIN, "rida", "badpass");
            c.expectError(Protocol.E_INVALID_CREDENTIALS);
            c.send(Protocol.LOGIN, "RIDA", "pw1234");
            assertEquals("rida", c.expectOk(Protocol.LOGIN).arg(1));
            c.expect(m -> m.is(Protocol.ROOM_STATE) && "Lobby".equals(m.arg(1)), 3000, "lobby state");
        }
    }

    @Test
    public void sameAccountCannotBeOnlineTwice() throws Exception {
        try (TestClient a = new TestClient(port).login("cecilia", "pw1234");
             TestClient b = new TestClient(port)) {
            b.send(Protocol.LOGIN, "cecilia", "pw1234");
            b.expectError(Protocol.E_ALREADY_ONLINE);
        }
    }

    @Test
    public void chatIsBroadcastAndStoredAsHistory() throws Exception {
        try (TestClient a = new TestClient(port).login("alice", "pw1234");
             TestClient b = new TestClient(port).login("bob", "pw1234")) {
            a.send(Protocol.CHAT, "hello | world");
            Message m = b.expect(x -> x.is(Protocol.CHAT_MSG) && "alice".equals(x.arg(1)), 3000, "chat");
            assertEquals("Lobby", m.arg(0));
            assertEquals("hello | world", m.arg(2));
        }
        // a new client receives the stored history when entering the lobby (read from the DB)
        try (TestClient c = new TestClient(port).login("carol", "pw1234")) {
            Message h = c.expect(x -> x.is(Protocol.CHAT_MSG), 3000, "history");
            assertEquals("hello | world", h.arg(2));
        }
    }

    @Test
    public void malformedInputDoesNotKillTheConnection() throws Exception {
        try (TestClient c = new TestClient(port).login("dave", "pw1234")) {
            c.sendRaw("NONSENSE|||");
            c.expectError(Protocol.E_BAD_REQUEST);
            c.send(Protocol.JOIN_ROOM, "abc");
            c.expectError(Protocol.E_NO_SUCH_ROOM);
            c.send(Protocol.PING);
            c.expect(Protocol.PONG);
        }
    }

    @Test
    public void completeGameBetweenTwoPlayers() throws Exception {
        try (TestClient a = new TestClient(port).login("alice", "pw1234");
             TestClient b = new TestClient(port).login("bob", "pw1234")) {
            a.send(Protocol.CREATE_ROOM, "Final room");
            int roomId = Integer.parseInt(a.expectOk(Protocol.CREATE_ROOM).arg(1));
            b.expect(m -> m.is(Protocol.ROOMS) && m.args().toString().contains("Final room"), 3000, "room list");
            b.send(Protocol.START_GAME);
            b.expect(Protocol.ERROR); // bob is in the lobby
            b.send(Protocol.JOIN_ROOM, roomId);
            a.expect(m -> m.is(Protocol.ROOM_STATE) && m.arg(4).contains("bob"), 3000, "bob joined");
            b.send(Protocol.START_GAME);
            b.expectError(Protocol.E_NOT_HOST);

            a.send(Protocol.START_GAME);
            assertEquals(3, a.expect(Protocol.GAME_START).argInt(0, 0));
            for (int i = 0; i < 3; i++) {
                final int idx = i;
                a.expect(m -> m.is(Protocol.QUESTION) && m.argInt(0, -1) == idx, 3000, "question " + i);
                b.expect(m -> m.is(Protocol.QUESTION) && m.argInt(0, -1) == idx, 3000, "question " + i);
                a.send(Protocol.ANSWER, i, "A");   // always right
                a.expect(Protocol.ANSWER_ACK);
                b.send(Protocol.ANSWER, i, "C");   // always wrong
                b.expect(Protocol.ANSWER_ACK);
                assertEquals("A", a.expect(Protocol.ROUND_END).arg(1));
            }
            Message over = b.expect(m -> m.is(Protocol.GAME_OVER), 5000, "game over");
            assertEquals("alice", over.arg(0));
            assertTrue(over.arg(1).startsWith("alice:"));
            assertTrue(over.arg(1).endsWith("bob:0"));

            // results were written to the database
            a.send(Protocol.LEADERBOARD);
            Message lb = a.expect(Protocol.LEADERBOARD_DATA);
            assertTrue(lb.arg(0).startsWith("alice:"));
            assertEquals(2, lb.argCount());
        }
    }

    @Test
    public void playerDisconnectingMidGameLetsTheOthersFinish() throws Exception {
        try (TestClient a = new TestClient(port).login("alice", "pw1234")) {
            TestClient b = new TestClient(port).login("bob", "pw1234");
            a.send(Protocol.CREATE_ROOM, "r");
            int id = Integer.parseInt(a.expectOk(Protocol.CREATE_ROOM).arg(1));
            b.send(Protocol.JOIN_ROOM, id);
            a.expect(m -> m.is(Protocol.ROOM_STATE) && m.arg(4).contains("bob"), 3000, "bob joined");
            a.send(Protocol.START_GAME);
            a.expect(m -> m.is(Protocol.QUESTION), 3000, "question");
            b.crash();
            a.expect(m -> m.is(Protocol.SYSTEM) && m.arg(0).contains("bob left"), 3000, "bob left");
            for (int i = 0; i < 3; i++) {
                if (i > 0) {
                    final int idx = i;
                    a.expect(m -> m.is(Protocol.QUESTION) && m.argInt(0, -1) == idx, 3000, "question " + i);
                }
                a.send(Protocol.ANSWER, i, "A");
            }
            assertEquals("alice", a.expect(m -> m.is(Protocol.GAME_OVER), 5000, "game over").arg(0));
        }
    }

    @Test
    public void emptyRoomsAreRemoved() throws Exception {
        try (TestClient a = new TestClient(port).login("alice", "pw1234")) {
            a.send(Protocol.CREATE_ROOM, "temp");
            int id = Integer.parseInt(a.expectOk(Protocol.CREATE_ROOM).arg(1));
            a.send(Protocol.LEAVE_ROOM);
            a.expect(m -> m.is(Protocol.ROOM_STATE) && "0".equals(m.arg(0)), 3000, "back in lobby");
            a.send(Protocol.JOIN_ROOM, id);
            a.expectError(Protocol.E_NO_SUCH_ROOM);
        }
    }
}
