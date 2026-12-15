package quizarena.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import quizarena.common.Question;
import quizarena.server.db.Repositories.ChatLine;
import quizarena.server.db.Repositories.ChatRepository;
import quizarena.server.db.Repositories.Credentials;
import quizarena.server.db.Repositories.LeaderboardEntry;
import quizarena.server.db.Repositories.QuestionRepository;
import quizarena.server.db.Repositories.ScoreRepository;
import quizarena.server.db.Repositories.UserRepository;

/**
 * In-memory stubs of the database interfaces. They let the server and game logic be
 * tested without a real database, and with fully predictable questions (answer is always A).
 */
public final class StubRepositories implements UserRepository, QuestionRepository, ScoreRepository, ChatRepository {

    public final Map<String, Credentials> users = new ConcurrentHashMap<>();
    public final List<Map<String, Integer>> savedGames = new CopyOnWriteArrayList<>();
    public final List<String> savedWinners = new CopyOnWriteArrayList<>();
    public final List<ChatLine> chat = new CopyOnWriteArrayList<>();
    public volatile boolean failChat;
    private final int questionCount;

    public StubRepositories(int questionCount) {
        this.questionCount = questionCount;
    }

    /** Questions whose correct answer is always 'A'. */
    public static List<Question> fixedQuestions(int n) {
        List<Question> qs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            qs.add(new Question(i + 1, "Question " + (i + 1), "right", "wrong1", "wrong2", "wrong3", 'A', "Test"));
        }
        return qs;
    }

    @Override
    public boolean register(String username, String hash, String salt) {
        return users.putIfAbsent(username.toLowerCase(), new Credentials(username.toLowerCase(), hash, salt)) == null;
    }

    @Override
    public Optional<Credentials> find(String username) {
        return Optional.ofNullable(users.get(username.toLowerCase()));
    }

    @Override
    public List<Question> randomQuestions(int n) {
        return fixedQuestions(Math.min(n, questionCount));
    }

    @Override
    public int count() {
        return questionCount;
    }

    @Override
    public int saveGame(String winner, Map<String, Integer> scores) {
        savedWinners.add(winner);
        savedGames.add(scores);
        return savedGames.size();
    }

    @Override
    public List<LeaderboardEntry> leaderboard(int limit) {
        Map<String, int[]> agg = new ConcurrentHashMap<>();
        for (Map<String, Integer> g : savedGames) {
            for (Map.Entry<String, Integer> e : g.entrySet()) {
                int[] a = agg.computeIfAbsent(e.getKey(), k -> new int[3]);
                a[0] += e.getValue();
                a[1]++;
                a[2] = Math.max(a[2], e.getValue());
            }
        }
        List<LeaderboardEntry> out = new ArrayList<>();
        for (Map.Entry<String, int[]> e : agg.entrySet()) {
            out.add(new LeaderboardEntry(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]));
        }
        out.sort((x, y) -> y.totalScore - x.totalScore);
        return out.subList(0, Math.min(limit, out.size()));
    }

    @Override
    public void save(String room, String username, String text, String time) {
        if (failChat) {
            throw new RuntimeException("simulated database failure");
        }
        chat.add(new ChatLine(room, username, text, time));
    }

    @Override
    public List<ChatLine> recent(String room, int limit) {
        List<ChatLine> out = new ArrayList<>();
        for (ChatLine l : chat) {
            if (l.room.equals(room)) {
                out.add(l);
            }
        }
        Collections.reverse(out);
        out = out.subList(0, Math.min(limit, out.size()));
        Collections.reverse(out);
        return new ArrayList<>(out);
    }
}
