package quizarena.server;

import java.util.List;

/** Observer interface for the server monitor GUI (or any other observer). */
public interface ServerEventListener {

    void onLog(String line);

    /** Called whenever a connection opens/closes or a user logs in/out. */
    void onClientsChanged(List<String> onlineUsers, int openConnections);
}
