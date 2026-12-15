package quizarena.common;

import java.util.Collections;
import java.util.List;

/** An immutable, decoded protocol message: a command plus its arguments. */
public final class Message {

    private final String command;
    private final List<String> args;

    public Message(String command, List<String> args) {
        this.command = command;
        this.args = Collections.unmodifiableList(args);
    }

    public String command() {
        return command;
    }

    public List<String> args() {
        return args;
    }

    public int argCount() {
        return args.size();
    }

    /** Returns argument i, or "" if it does not exist. */
    public String arg(int i) {
        return i < args.size() ? args.get(i) : "";
    }

    /** Returns argument i as an int, or the default value if missing or not a number. */
    public int argInt(int i, int defaultValue) {
        try {
            return Integer.parseInt(arg(i).trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public boolean is(String cmd) {
        return command.equals(cmd);
    }

    @Override
    public String toString() {
        return Protocol.encode(command, args.toArray());
    }
}
