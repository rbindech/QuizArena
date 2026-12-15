package quizarena.server.db;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import quizarena.common.Question;

/**
 * Data-access interfaces used by the server. The server only depends on these
 * interfaces, so the database can be replaced by stubs in unit tests
 * (see src/test/.../StubRepositories).
 */
public final class Repositories {

    private Repositories() {
    }

    /** Stored credentials of one user. */
    public static final class Credentials {
        public final String username;
        public final String hash;
        public final String salt;

        public Credentials(String username, String hash, String salt) {
            this.username = username;
            this.hash = hash;
            this.salt = salt;
        }
    }

    /** One row of the leaderboard. */
    public static final class LeaderboardEntry {
        public final String username;
        public final int totalScore;
        public final int gamesPlayed;
        public final int bestScore;

        public LeaderboardEntry(String username, int totalScore, int gamesPlayed, int bestScore) {
            this.username = username;
            this.totalScore = totalScore;
            this.gamesPlayed = gamesPlayed;
            this.bestScore = bestScore;
        }
    }

    /** One stored chat line. */
    public static final class ChatLine {
        public final String room;
        public final String username;
        public final String text;
        public final String time;

        public ChatLine(String room, String username, String text, String time) {
            this.room = room;
            this.username = username;
            this.text = text;
            this.time = time;
        }
    }

    public interface UserRepository {
        /** @return false if the username is already taken. */
        boolean register(String username, String hash, String salt);

        Optional<Credentials> find(String username);
    }

    public interface QuestionRepository {
        /** Returns up to {@code n} distinct random questions. */
        List<Question> randomQuestions(int n);

        int count();
    }

    public interface ScoreRepository {
        /** Persists one finished game. @return the generated game id. */
        int saveGame(String winner, Map<String, Integer> scores);

        List<LeaderboardEntry> leaderboard(int limit);
    }

    public interface ChatRepository {
        void save(String room, String username, String text, String time);

        /** Most recent lines of a room, oldest first. */
        List<ChatLine> recent(String room, int limit);
    }
}
