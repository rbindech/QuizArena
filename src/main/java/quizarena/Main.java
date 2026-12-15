package quizarena;

import java.util.Arrays;

import quizarena.client.ClientApp;
import quizarena.server.ServerMain;
import quizarena.tools.LoadTest;

/**
 * Single entry point of QuizArena.jar.
 * <pre>
 *   java -jar QuizArena.jar                     -> client (localhost:5555)
 *   java -jar QuizArena.jar client [host] [port]
 *   java -jar QuizArena.jar server [port] [--nogui] [--db folder]
 *   java -jar QuizArena.jar loadtest [host] [port] [clients] [seconds]
 * </pre>
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        String mode = args.length == 0 ? "client" : args[0].toLowerCase();
        String[] rest = args.length == 0 ? new String[0] : Arrays.copyOfRange(args, 1, args.length);
        switch (mode) {
            case "server":
                ServerMain.main(rest);
                break;
            case "loadtest":
                LoadTest.main(rest);
                break;
            case "client":
                ClientApp.main(rest);
                break;
            default:
                System.err.println("Usage: java -jar QuizArena.jar [client [host] [port] | server [port] [--nogui] | loadtest ...]");
                System.exit(2);
        }
    }
}
