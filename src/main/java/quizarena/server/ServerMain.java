package quizarena.server;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.net.BindException;
import java.sql.SQLException;

import javax.swing.SwingUtilities;

import quizarena.common.Protocol;
import quizarena.server.db.Database;
import quizarena.server.db.JdbcRepositories;

/**
 * Starts the server.
 * <pre>
 *   java -jar QuizArena.jar server [port] [--nogui] [--db folder]
 * </pre>
 */
public final class ServerMain {

    private ServerMain() {
    }

    public static void main(String[] args) {
        int port = Protocol.DEFAULT_PORT;
        boolean gui = !GraphicsEnvironment.isHeadless();
        String dbFolder = "quizarena-db";
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if ("--nogui".equals(a)) {
                gui = false;
            } else if ("--db".equals(a) && i + 1 < args.length) {
                dbFolder = args[++i];
            } else {
                try {
                    port = Integer.parseInt(a);
                } catch (NumberFormatException e) {
                    System.err.println("Unknown argument: " + a);
                    System.err.println("Usage: server [port] [--nogui] [--db folder]");
                    System.exit(2);
                }
            }
        }

        Database db;
        try {
            db = new Database("jdbc:derby:" + dbFolder + ";create=true");
        } catch (SQLException e) {
            System.err.println("Cannot open the database '" + dbFolder + "': " + e.getMessage());
            System.err.println("Is another server already using this folder? Stop it or use --db otherFolder.");
            System.exit(1);
            return;
        }
        JdbcRepositories repo = new JdbcRepositories(db);
        QuizServer server = new QuizServer(new ServerConfig().port(port), repo, repo, repo, repo);

        if (gui) {
            final Database dbRef = db;
            try { // create the monitor before start() so it receives the first log lines
                SwingUtilities.invokeAndWait(() -> new ServerMonitorFrame(server, dbRef).setVisible(true));
            } catch (Exception e) {
                System.err.println("Server monitor window unavailable, continuing in console mode: " + e);
            }
        }
        try {
            server.start();
        } catch (BindException e) {
            System.err.println("Port " + port + " is already in use. Choose another port: server <port>");
            db.close();
            System.exit(1);
        } catch (IOException e) {
            System.err.println("Cannot start server: " + e.getMessage());
            db.close();
            System.exit(1);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop();
            db.close();
        }, "shutdown-hook"));
    }
}
