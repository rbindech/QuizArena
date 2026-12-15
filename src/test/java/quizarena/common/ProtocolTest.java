package quizarena.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Unit tests of the wire format shared by client and server. */
public class ProtocolTest {

    @Test
    public void encodeSimpleCommand() {
        assertEquals("LOGIN|alice|secret", Protocol.encode(Protocol.LOGIN, "alice", "secret"));
        assertEquals("PING", Protocol.encode(Protocol.PING));
    }

    @Test
    public void roundTripWithSpecialCharacters() {
        String nasty = "a|b\\c\nd\re | \\p";
        String line = Protocol.encode(Protocol.CHAT, nasty, "", 42);
        assertFalse("encoded line must stay on one line", line.contains("\n"));
        Message m = Protocol.decode(line);
        assertEquals(Protocol.CHAT, m.command());
        assertEquals(3, m.argCount());
        assertEquals(nasty, m.arg(0));
        assertEquals("", m.arg(1));
        assertEquals(42, m.argInt(2, -1));
    }

    @Test
    public void decodeIsCaseInsensitiveForCommand() {
        assertTrue(Protocol.decode("ping").is(Protocol.PING));
    }

    @Test
    public void missingAndInvalidArgumentsHaveSafeDefaults() {
        Message m = Protocol.decode("JOIN_ROOM|abc");
        assertEquals(-1, m.argInt(0, -1));
        assertEquals("", m.arg(5));
        assertEquals(7, m.argInt(5, 7));
    }

    @Test
    public void nullArgumentIsEncodedAsEmpty() {
        assertEquals("X|", Protocol.encode("X", (Object) null));
    }

    @Test
    public void validationRules() {
        assertTrue(Validation.isValidUsername("rida_99"));
        assertFalse(Validation.isValidUsername("ab"));
        assertFalse(Validation.isValidUsername("has space"));
        assertFalse(Validation.isValidUsername("pipe|name"));
        assertTrue(Validation.isValidRoomName("Fun room-1"));
        assertFalse(Validation.isValidRoomName("bad:name"));
        assertFalse(Validation.isValidChat("   "));
        assertFalse(Validation.isValidChat(new String(new char[301]).replace('\0', 'x')));
    }
}
