package quizarena.server.db;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Embedded Apache Derby database (no separate DB server to install).
 * Creates the schema on first start and seeds the question bank from
 * {@code /questions.txt} on the classpath.
 */
public final class Database implements AutoCloseable {

    /** Used to silence derby.log (see static block). */
    public static final OutputStream DEV_NULL = new OutputStream() {
        @Override
        public void write(int b) {
        }
    };

    static {
        System.setProperty("derby.stream.error.field", Database.class.getName() + ".DEV_NULL");
    }

    private final String url;
    private final String baseUrl;

    /**
     * @param url JDBC URL, e.g. {@code jdbc:derby:quizarena-db;create=true}
     *            or {@code jdbc:derby:memory:test;create=true} for tests.
     */
    public Database(String url) throws SQLException {
        this.url = url;
        int semi = url.indexOf(';');
        this.baseUrl = semi < 0 ? url : url.substring(0, semi);
        try {
            Class.forName("org.apache.derby.jdbc.EmbeddedDriver");
        } catch (ClassNotFoundException e) {
            throw new SQLException("Derby driver not found on the classpath (lib/derby-*.jar)", e);
        }
        try (Connection c = connect()) {
            createSchema(c);
            seedQuestions(c);
        }
    }

    /** Opens a new connection. Callers must close it (try-with-resources). */
    public Connection connect() throws SQLException {
        return DriverManager.getConnection(url);
    }

    private static boolean tableExists(Connection c, String table) throws SQLException {
        DatabaseMetaData md = c.getMetaData();
        try (ResultSet rs = md.getTables(null, null, table.toUpperCase(), new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    private static void createSchema(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            if (!tableExists(c, "users")) {
                st.executeUpdate("CREATE TABLE users ("
                        + " username VARCHAR(16) PRIMARY KEY,"
                        + " pass_hash VARCHAR(64) NOT NULL,"
                        + " salt VARCHAR(32) NOT NULL,"
                        + " created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
            }
            if (!tableExists(c, "questions")) {
                st.executeUpdate("CREATE TABLE questions ("
                        + " id INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,"
                        + " category VARCHAR(40) NOT NULL,"
                        + " text VARCHAR(300) NOT NULL,"
                        + " opt_a VARCHAR(120) NOT NULL, opt_b VARCHAR(120) NOT NULL,"
                        + " opt_c VARCHAR(120) NOT NULL, opt_d VARCHAR(120) NOT NULL,"
                        + " correct CHAR(1) NOT NULL)");
            }
            if (!tableExists(c, "games")) {
                st.executeUpdate("CREATE TABLE games ("
                        + " id INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,"
                        + " played_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,"
                        + " winner VARCHAR(16),"
                        + " players INT NOT NULL)");
            }
            if (!tableExists(c, "game_scores")) {
                st.executeUpdate("CREATE TABLE game_scores ("
                        + " game_id INT NOT NULL REFERENCES games(id),"
                        + " username VARCHAR(16) NOT NULL,"
                        + " score INT NOT NULL,"
                        + " PRIMARY KEY (game_id, username))");
            }
            if (!tableExists(c, "chat_messages")) {
                st.executeUpdate("CREATE TABLE chat_messages ("
                        + " id INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,"
                        + " room VARCHAR(30) NOT NULL,"
                        + " username VARCHAR(16) NOT NULL,"
                        + " text VARCHAR(300) NOT NULL,"
                        + " sent_time VARCHAR(8) NOT NULL,"
                        + " sent_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
            }
        }
    }

    /** Loads questions.txt (format: category|question|A|B|C|D|correctLetter) if the table is empty. */
    private static void seedQuestions(Connection c) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM questions")) {
            rs.next();
            if (rs.getInt(1) > 0) {
                return;
            }
        }
        InputStream in = Database.class.getResourceAsStream("/questions.txt");
        if (in == null) {
            return;
        }
        String sql = "INSERT INTO questions (category, text, opt_a, opt_b, opt_c, opt_d, correct) VALUES (?,?,?,?,?,?,?)";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
             PreparedStatement ps = c.prepareStatement(sql)) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] p = line.split("\\|");
                if (p.length != 7) {
                    continue;
                }
                for (int i = 0; i < 7; i++) {
                    ps.setString(i + 1, p[i].trim());
                }
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (java.io.IOException e) {
            throw new SQLException("Cannot read questions.txt", e);
        }
    }

    /** Shuts down this embedded database cleanly. */
    @Override
    public void close() {
        try {
            DriverManager.getConnection(baseUrl + ";shutdown=true").close();
        } catch (SQLException expected) {
            // Derby always signals a successful shutdown with SQLState 08006.
        }
    }

    /** Drops an in-memory database (tests only). */
    public void drop() {
        try {
            DriverManager.getConnection(baseUrl + ";drop=true").close();
        } catch (SQLException expected) {
            // 08006 = dropped successfully
        }
    }
}
