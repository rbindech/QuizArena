package quizarena.server;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import quizarena.common.Message;
import quizarena.common.Protocol;

/** Stub client used by unit tests: records every line the server would send. */
public final class RecordingEndpoint implements ClientEndpoint {

    private final String username;
    public final List<String> lines = new CopyOnWriteArrayList<>();

    public RecordingEndpoint(String username) {
        this.username = username;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public void send(String line) {
        lines.add(line);
    }

    public List<Message> messages(String command) {
        List<Message> out = new ArrayList<>();
        for (String l : lines) {
            Message m = Protocol.decode(l);
            if (m.is(command)) {
                out.add(m);
            }
        }
        return out;
    }
}
