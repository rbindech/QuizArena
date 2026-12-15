package quizarena.client;

import javax.swing.SwingUtilities;

import quizarena.client.gui.LoginFrame;
import quizarena.client.gui.Theme;
import quizarena.common.Protocol;

/**
 * Starts the Swing client.
 * <pre>
 *   java -jar QuizArena.jar client [host] [port]
 * </pre>
 */
public final class ClientApp {

    private ClientApp() {
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 1) {
            try {
                port = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                System.err.println("Invalid port '" + args[1] + "', using " + port);
            }
        }
        final int p = port;
        SwingUtilities.invokeLater(() -> {
            Theme.install();
            new LoginFrame(host, p).setVisible(true);
        });
    }
}
