package quizarena.server;

/**
 * What a {@link Room} and a {@link GameSession} need to know about a connected player.
 * {@link ClientHandler} implements it for real sockets; tests use a recording stub.
 */
public interface ClientEndpoint {

    String getUsername();

    /** Sends one already-encoded protocol line to this client. */
    void send(String line);
}
