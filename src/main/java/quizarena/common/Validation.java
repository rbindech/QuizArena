package quizarena.common;

import java.util.regex.Pattern;

/** Input rules shared by the client (early feedback) and the server (enforcement). */
public final class Validation {

    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final Pattern ROOM_NAME = Pattern.compile("[A-Za-z0-9 _-]{1,20}");
    public static final int MIN_PASSWORD = 4;
    public static final int MAX_PASSWORD = 64;
    public static final int MAX_CHAT = 300;

    private Validation() {
    }

    public static boolean isValidUsername(String u) {
        return u != null && USERNAME.matcher(u).matches();
    }

    public static boolean isValidPassword(String p) {
        return p != null && p.length() >= MIN_PASSWORD && p.length() <= MAX_PASSWORD;
    }

    public static boolean isValidRoomName(String r) {
        return r != null && ROOM_NAME.matcher(r).matches() && !r.trim().isEmpty();
    }

    public static boolean isValidChat(String text) {
        return text != null && !text.trim().isEmpty() && text.length() <= MAX_CHAT;
    }
}
