package quizarena.common;

import java.util.ArrayList;
import java.util.List;

/**
 * QuizArena text protocol (version 1.0).
 *
 * <p>Every message is a single line terminated by '\n'. A line consists of a
 * command name followed by zero or more arguments, separated by '|'.
 * Inside arguments the characters '\', '|', CR and LF are escaped as
 * "\\", "\p", "\r" and "\n" so that any text (e.g. chat) can be carried safely.</p>
 *
 * <pre>
 *   LOGIN|alice|secret
 *   CHAT_MSG|Lobby|alice|hello \p world|19:30:02
 * </pre>
 */
public final class Protocol {

    public static final String VERSION = "1.0";
    public static final int DEFAULT_PORT = 5555;
    public static final char SEPARATOR = '|';

    // ---- Client -> Server -------------------------------------------------
    public static final String HELLO = "HELLO";             // HELLO|version
    public static final String REGISTER = "REGISTER";       // REGISTER|user|password
    public static final String LOGIN = "LOGIN";             // LOGIN|user|password
    public static final String CHAT = "CHAT";               // CHAT|text
    public static final String LIST_ROOMS = "LIST_ROOMS";   // LIST_ROOMS
    public static final String CREATE_ROOM = "CREATE_ROOM"; // CREATE_ROOM|name
    public static final String JOIN_ROOM = "JOIN_ROOM";     // JOIN_ROOM|roomId
    public static final String LEAVE_ROOM = "LEAVE_ROOM";   // LEAVE_ROOM
    public static final String START_GAME = "START_GAME";   // START_GAME
    public static final String ANSWER = "ANSWER";           // ANSWER|questionIndex|A..D
    public static final String LEADERBOARD = "LEADERBOARD"; // LEADERBOARD
    public static final String QUIT = "QUIT";               // QUIT

    // ---- Both directions --------------------------------------------------
    public static final String PING = "PING";
    public static final String PONG = "PONG";

    // ---- Server -> Client -------------------------------------------------
    public static final String WELCOME = "WELCOME";         // WELCOME|version|serverName
    public static final String OK = "OK";                   // OK|command|detail
    public static final String ERROR = "ERROR";             // ERROR|code|human readable message
    public static final String CHAT_MSG = "CHAT_MSG";       // CHAT_MSG|room|user|text|HH:mm:ss
    public static final String SYSTEM = "SYSTEM";           // SYSTEM|text
    public static final String ROOMS = "ROOMS";             // ROOMS|id:name:count:max:state|...
    public static final String ROOM_STATE = "ROOM_STATE";   // ROOM_STATE|id|name|host|state|user1,user2
    public static final String USERS = "USERS";             // USERS|user1|user2|... (online users)
    public static final String GAME_START = "GAME_START";   // GAME_START|totalQuestions|secondsPerQuestion
    public static final String QUESTION = "QUESTION";       // QUESTION|index|total|text|A|B|C|D|seconds
    public static final String ANSWER_ACK = "ANSWER_ACK";   // ANSWER_ACK|index
    public static final String ROUND_END = "ROUND_END";     // ROUND_END|index|correctLetter|user:score,...
    public static final String GAME_OVER = "GAME_OVER";     // GAME_OVER|winner|user:score,...
    public static final String LEADERBOARD_DATA = "LEADERBOARD_DATA"; // LEADERBOARD_DATA|user:total:games:best|...
    public static final String BYE = "BYE";                 // BYE
    public static final String SERVER_SHUTDOWN = "SERVER_SHUTDOWN"; // SERVER_SHUTDOWN|reason

    // ---- Error codes ------------------------------------------------------
    public static final String E_BAD_REQUEST = "BAD_REQUEST";
    public static final String E_NOT_LOGGED_IN = "NOT_LOGGED_IN";
    public static final String E_ALREADY_LOGGED_IN = "ALREADY_LOGGED_IN";
    public static final String E_USER_EXISTS = "USER_EXISTS";
    public static final String E_INVALID_CREDENTIALS = "INVALID_CREDENTIALS";
    public static final String E_ALREADY_ONLINE = "ALREADY_ONLINE";
    public static final String E_INVALID_INPUT = "INVALID_INPUT";
    public static final String E_NO_SUCH_ROOM = "NO_SUCH_ROOM";
    public static final String E_ROOM_FULL = "ROOM_FULL";
    public static final String E_GAME_RUNNING = "GAME_RUNNING";
    public static final String E_NOT_HOST = "NOT_HOST";
    public static final String E_VERSION = "VERSION_MISMATCH";
    public static final String E_SERVER = "SERVER_ERROR";

    private Protocol() {
    }

    /** Builds a protocol line (without the trailing newline). */
    public static String encode(String command, Object... args) {
        StringBuilder sb = new StringBuilder(command);
        for (Object a : args) {
            sb.append(SEPARATOR).append(escape(a == null ? "" : String.valueOf(a)));
        }
        return sb.toString();
    }

    /** Parses one protocol line. Never returns null; an empty line gives an empty command. */
    public static Message decode(String line) {
        if (line == null) {
            throw new IllegalArgumentException("line is null");
        }
        List<String> parts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean escaping = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaping) {
                switch (c) {
                    case 'p': cur.append('|'); break;
                    case 'n': cur.append('\n'); break;
                    case 'r': cur.append('\r'); break;
                    case '\\': cur.append('\\'); break;
                    default: cur.append(c); // unknown escape: keep the character
                }
                escaping = false;
            } else if (c == '\\') {
                escaping = true;
            } else if (c == SEPARATOR) {
                parts.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        parts.add(cur.toString());
        String command = parts.remove(0).trim().toUpperCase();
        return new Message(command, parts);
    }

    public static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '|': sb.append("\\p"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }
}
