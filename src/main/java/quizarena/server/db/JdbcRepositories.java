package quizarena.server.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import quizarena.common.Question;
import quizarena.server.db.Repositories.ChatLine;
import quizarena.server.db.Repositories.ChatRepository;
import quizarena.server.db.Repositories.Credentials;
import quizarena.server.db.Repositories.LeaderboardEntry;
import quizarena.server.db.Repositories.QuestionRepository;
import quizarena.server.db.Repositories.ScoreRepository;
import quizarena.server.db.Repositories.UserRepository;

/** JDBC implementations of all repositories, backed by {@link Database}. */
public final class JdbcRepositories implements UserRepository, QuestionRepository, ScoreRepository, ChatRepository {

    private final Database db;

    public JdbcRepositories(Database db) {
        this.db = db;
    }

    /** Wraps SQLExceptions so callers (the server) can handle one runtime type. */
    public static final class DataAccessException extends RuntimeException {
        public DataAccessException(String msg, Throwable cause) {
            super(msg, cause);
        }
    }

    // ------------------------------------------------------------- users
    @Override
    public boolean register(String username, String hash, String salt) {
        String sql = "INSERT INTO users (username, pass_hash, salt) VALUES (?,?,?)";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username.toLowerCase());
            ps.setString(2, hash);
            ps.setString(3, salt);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) { // duplicate primary key
                return false;
            }
            throw new DataAccessException("register failed", e);
        }
    }

    @Override
    public Optional<Credentials> find(String username) {
        String sql = "SELECT username, pass_hash, salt FROM users WHERE username = ?";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username.toLowerCase());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new Credentials(rs.getString(1), rs.getString(2), rs.getString(3)));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("find user failed", e);
        }
    }

    // --------------------------------------------------------- questions
    @Override
    public List<Question> randomQuestions(int n) {
        List<Question> all = new ArrayList<>();
        String sql = "SELECT id, text, opt_a, opt_b, opt_c, opt_d, correct, category FROM questions";
        try (Connection c = db.connect(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                all.add(new Question(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7).charAt(0), rs.getString(8)));
            }
        } catch (SQLException e) {
            throw new DataAccessException("load questions failed", e);
        }
        Collections.shuffle(all);
        return new ArrayList<>(all.subList(0, Math.min(n, all.size())));
    }

    @Override
    public int count() {
        try (Connection c = db.connect(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM questions")) {
            rs.next();
            return rs.getInt(1);
        } catch (SQLException e) {
            throw new DataAccessException("count questions failed", e);
        }
    }

    // ------------------------------------------------------------ scores
    @Override
    public int saveGame(String winner, Map<String, Integer> scores) {
        try (Connection c = db.connect()) {
            c.setAutoCommit(false); // one transaction for the game and all its scores
            try {
                int gameId;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO games (winner, players) VALUES (?,?)", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, winner);
                    ps.setInt(2, scores.size());
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        gameId = keys.getInt(1);
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO game_scores (game_id, username, score) VALUES (?,?,?)")) {
                    for (Map.Entry<String, Integer> e : scores.entrySet()) {
                        ps.setInt(1, gameId);
                        ps.setString(2, e.getKey().toLowerCase());
                        ps.setInt(3, e.getValue());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                c.commit();
                return gameId;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("save game failed", e);
        }
    }

    @Override
    public List<LeaderboardEntry> leaderboard(int limit) {
        String sql = "SELECT username, SUM(score) AS total, COUNT(*) AS games, MAX(score) AS best"
                + " FROM game_scores GROUP BY username ORDER BY total DESC, best DESC, username";
        List<LeaderboardEntry> out = new ArrayList<>();
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setMaxRows(limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new LeaderboardEntry(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4)));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("leaderboard failed", e);
        }
        return out;
    }

    // -------------------------------------------------------------- chat
    @Override
    public void save(String room, String username, String text, String time) {
        String sql = "INSERT INTO chat_messages (room, username, text, sent_time) VALUES (?,?,?,?)";
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, room);
            ps.setString(2, username);
            ps.setString(3, text);
            ps.setString(4, time);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("save chat failed", e);
        }
    }

    @Override
    public List<ChatLine> recent(String room, int limit) {
        String sql = "SELECT room, username, text, sent_time FROM chat_messages WHERE room = ? ORDER BY id DESC";
        List<ChatLine> out = new ArrayList<>();
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setMaxRows(limit);
            ps.setString(1, room);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new ChatLine(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("load chat failed", e);
        }
        Collections.reverse(out);
        return out;
    }
}
