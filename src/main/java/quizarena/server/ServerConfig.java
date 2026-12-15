package quizarena.server;

import quizarena.common.Protocol;

/** Tunable server parameters (defaults are used in production, tests shorten the timings). */
public final class ServerConfig {

    public int port = Protocol.DEFAULT_PORT;
    public String serverName = "QuizArena Server";
    public int questionsPerGame = 5;
    public long questionMillis = 15_000;
    public long pauseMillis = 3_000;
    public long heartbeatIntervalMillis = 5_000;
    /** A client that sends nothing (not even PONG) for this long is considered down. */
    public long clientTimeoutMillis = 15_000;
    public int maxPlayersPerRoom = 6;
    public int maxConnections = 200;
    public int chatHistoryLines = 10;

    public ServerConfig port(int p) {
        this.port = p;
        return this;
    }
}
