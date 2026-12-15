package quizarena.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import quizarena.common.Question;
import quizarena.server.db.Database;
import quizarena.server.db.JdbcRepositories;
import quizarena.server.db.PasswordHasher;
import quizarena.server.db.Repositories.ChatLine;
import quizarena.server.db.Repositories.LeaderboardEntry;

/** DB connectivity tests against a real (in-memory) Apache Derby database. */
public class DatabaseTest {

    private static int counter;
    private Database db;
    private JdbcRepositories repo;

    @Before
    public void setUp() throws Exception {
        db = new Database("jdbc:derby:memory:dbtest" + (counter++) + ";create=true");
        repo = new JdbcRepositories(db);
    }

    @After
    public void tearDown() {
        db.drop();
    }

    @Test
    public void questionBankIsSeededFromResourceFile() {
        assertTrue("at least 30 questions expected", repo.count() >= 30);
        List<Question> qs = repo.randomQuestions(5);
        assertEquals(5, qs.size());
        Set<Integer> ids = new HashSet<>();
        for (Question q : qs) {
            ids.add(q.getId());
            assertTrue(q.getCorrect() >= 'A' && q.getCorrect() <= 'D');
        }
        assertEquals("questions of one game are distinct", 5, ids.size());
    }

    @Test
    public void registerFindAndRejectDuplicates() {
        String salt = PasswordHasher.newSalt();
        assertTrue(repo.register("Rida", PasswordHasher.hash("pw1234", salt), salt));
        assertFalse("usernames are case-insensitive", repo.register("rida", "x", "y"));
        assertTrue(repo.find("RIDA").isPresent());
        assertTrue(PasswordHasher.verify("pw1234", salt, repo.find("rida").get().hash));
        assertFalse(repo.find("nobody").isPresent());
    }

    @Test
    public void passwordsAreSaltedAndHashed() {
        String s1 = PasswordHasher.newSalt();
        String s2 = PasswordHasher.newSalt();
        assertNotEquals(s1, s2);
        assertNotEquals(PasswordHasher.hash("same", s1), PasswordHasher.hash("same", s2));
        assertFalse(PasswordHasher.verify("wrong", s1, PasswordHasher.hash("same", s1)));
    }

    @Test
    public void gamesAreStoredAndLeaderboardIsOrdered() {
        Map<String, Integer> g1 = new LinkedHashMap<>();
        g1.put("alice", 300);
        g1.put("bob", 120);
        Map<String, Integer> g2 = new LinkedHashMap<>();
        g2.put("bob", 290);
        g2.put("carol", 50);
        int id1 = repo.saveGame("alice", g1);
        int id2 = repo.saveGame("bob", g2);
        assertNotEquals(id1, id2);

        List<LeaderboardEntry> top = repo.leaderboard(10);
        assertEquals(3, top.size());
        assertEquals("bob", top.get(0).username);   // 410
        assertEquals(410, top.get(0).totalScore);
        assertEquals(2, top.get(0).gamesPlayed);
        assertEquals(290, top.get(0).bestScore);
        assertEquals("alice", top.get(1).username); // 300
        assertEquals(1, repo.leaderboard(1).size());
    }

    @Test
    public void chatHistoryKeepsTheLastLinesInOrder() {
        for (int i = 1; i <= 15; i++) {
            repo.save("Lobby", "u" + i, "msg " + i, "10:00:00");
        }
        repo.save("Other", "x", "elsewhere", "10:00:00");
        List<ChatLine> last = repo.recent("Lobby", 10);
        assertEquals(10, last.size());
        assertEquals("msg 6", last.get(0).text);
        assertEquals("msg 15", last.get(9).text);
    }

    @Test
    public void reopeningAnExistingDatabaseKeepsData() throws Exception {
        repo.register("persist", "h", "s");
        Database again = new Database("jdbc:derby:memory:dbtest" + (counter - 1) + ";create=true");
        assertTrue(new JdbcRepositories(again).find("persist").isPresent());
        assertEquals("seeding must not duplicate questions", repo.count(), new JdbcRepositories(again).count());
    }
}
