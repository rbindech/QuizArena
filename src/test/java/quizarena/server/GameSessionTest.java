package quizarena.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import quizarena.common.Message;
import quizarena.common.Protocol;

/** Game rules tested in isolation with stub players, a stub database and a fake clock. */
public class GameSessionTest {

    private ScheduledExecutorService scheduler;
    private StubRepositories repo;
    private Room room;
    private RecordingEndpoint alice;
    private RecordingEndpoint bob;
    private final AtomicLong clock = new AtomicLong(1_000_000);
    private CountDownLatch finished;

    @Before
    public void setUp() {
        scheduler = Executors.newScheduledThreadPool(2);
        repo = new StubRepositories(10);
        room = new Room(1, "test", 6, false);
        alice = new RecordingEndpoint("alice");
        bob = new RecordingEndpoint("bob");
        room.tryAdd(alice);
        room.tryAdd(bob);
        finished = new CountDownLatch(1);
    }

    @After
    public void tearDown() {
        scheduler.shutdownNow();
    }

    private GameSession newGame(int questions, long questionMillis) {
        GameSession g = new GameSession(room, StubRepositories.fixedQuestions(questions), repo, scheduler,
                questionMillis, 20, clock::get, finished::countDown, msg -> { });
        room.setGame(g);
        return g;
    }

    private void waitForQuestion(RecordingEndpoint p, int index) throws InterruptedException {
        long end = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < end) {
            for (Message m : p.messages(Protocol.QUESTION)) {
                if (m.argInt(0, -1) == index) {
                    return;
                }
            }
            Thread.sleep(5);
        }
        throw new AssertionError("question " + index + " never arrived");
    }

    @Test
    public void fullGameScoresSpeedBonusAndSavesResult() throws Exception {
        GameSession g = newGame(2, 10_000);
        g.start();
        assertTrue(room.isPlaying());
        assertTrue(room.tryAdd(new RecordingEndpoint("late")) == Room.JoinResult.GAME_RUNNING);

        waitForQuestion(alice, 0);
        assertTrue(g.submitAnswer("alice", 0, "A"));           // instant: 100 + 50
        clock.addAndGet(5_000);
        assertTrue(g.submitAnswer("bob", 0, "B"));             // wrong: 0, round ends early
        waitForQuestion(alice, 1);
        clock.addAndGet(5_000);                                // half of the time left: 100 + 25
        assertTrue(g.submitAnswer("bob", 1, "a"));             // lower-case accepted
        clock.addAndGet(10_000);                               // after the deadline window: 100 + 0
        assertTrue(g.submitAnswer("alice", 1, "A"));

        assertTrue("game should finish", finished.await(3, TimeUnit.SECONDS));
        assertFalse(g.isRunning());
        assertEquals(Integer.valueOf(250), g.getScores().get("alice"));
        assertEquals(Integer.valueOf(125), g.getScores().get("bob"));
        assertEquals("alice", g.getWinner());
        assertEquals(1, repo.savedGames.size());
        assertEquals("alice", repo.savedWinners.get(0));

        List<Message> over = bob.messages(Protocol.GAME_OVER);
        assertEquals(1, over.size());
        assertEquals("alice:250,bob:125", over.get(0).arg(1));
        assertEquals("A", bob.messages(Protocol.ROUND_END).get(0).arg(1));
    }

    @Test
    public void duplicateWrongIndexAndOutsiderAnswersAreRejected() throws Exception {
        GameSession g = newGame(3, 10_000);
        g.start();
        waitForQuestion(alice, 0);
        assertFalse("wrong question index", g.submitAnswer("alice", 1, "A"));
        assertTrue(g.submitAnswer("alice", 0, "A"));
        assertFalse("second answer to the same question", g.submitAnswer("alice", 0, "A"));
        assertFalse("not a player of this game", g.submitAnswer("mallory", 0, "A"));
        g.cancel();
    }

    @Test
    public void roundEndsOnTimeoutWhenNobodyAnswers() throws Exception {
        GameSession g = newGame(1, 150);
        g.start();
        assertTrue(finished.await(3, TimeUnit.SECONDS));
        assertEquals(1, alice.messages(Protocol.ROUND_END).size());
        assertEquals(Integer.valueOf(0), g.getScores().get("alice"));
    }

    @Test
    public void playerLeavingDoesNotBlockTheRound() throws Exception {
        GameSession g = newGame(1, 10_000);
        g.start();
        waitForQuestion(alice, 0);
        assertTrue(g.submitAnswer("alice", 0, "A"));
        room.remove(bob);
        g.playerLeft("bob");                                   // everyone still present has answered
        assertTrue("game must end without waiting 10 s", finished.await(2, TimeUnit.SECONDS));
    }

    @Test
    public void gameIsCancelledWhenAllPlayersLeave() throws Exception {
        GameSession g = newGame(3, 10_000);
        g.start();
        g.playerLeft("alice");
        g.playerLeft("bob");
        assertTrue(finished.await(2, TimeUnit.SECONDS));
        assertFalse(g.isRunning());
        assertEquals("cancelled games are not saved", 0, repo.savedGames.size());
    }

    @Test
    public void hostRoleMovesToNextPlayer() {
        assertEquals("alice", room.getHost());
        room.remove(alice);
        assertEquals("bob", room.getHost());
    }

    @Test
    public void roomCapacityIsEnforced() {
        Room small = new Room(2, "small", 1, false);
        assertEquals(Room.JoinResult.OK, small.tryAdd(new RecordingEndpoint("a")));
        assertEquals(Room.JoinResult.FULL, small.tryAdd(new RecordingEndpoint("b")));
    }
}
