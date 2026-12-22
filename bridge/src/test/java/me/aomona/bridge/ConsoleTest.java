package me.aomona.bridge;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.util.*;
import java.nio.*;
import static java.nio.charset.StandardCharsets.UTF_8;

class ConsoleTest {
    @Test void exactRole() {
        var roles = List.of("1508419147413848176");
        assertTrue(Discord.authorized(roles.getFirst(), roles));
        assertFalse(Discord.authorized("Admin", roles));
        assertFalse(Discord.authorized("", List.of("")));
        assertFalse(Discord.authorized("1508419147413848177", roles));
    }

    @Test void validateBeforeConnecting() {
        assertEquals("say こんにちは", Console.command(" /say こんにちは "));
        for (String bad : List.of("/", "", "list\nstop", "list\0op", "あ".repeat(500)))
            assertThrows(IllegalArgumentException.class, () -> Console.command(bad));
        assertThrows(IllegalArgumentException.class, () -> new Console("test").run("proxy", "list"));
    }

    @Test void roster() {
        var s = Discord.formatPlayers(Map.of("survival", List.of("Bob", "Amy"), "lobby", List.of()));
        assertTrue(s.contains("オンライン 2人"));
        assertTrue(s.contains("`Amy` `Bob`"));
        assertTrue(s.contains("`lobby` (0)"));
        assertTrue(Discord.limit("a".repeat(2300)).length() < 2000);
    }

    @Test void protocol() throws Exception {
        var out = new ByteArrayOutputStream();
        byte[] data = "成功".getBytes(UTF_8);
        byte[] reply = ByteBuffer.allocate(14 + data.length).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(10 + data.length).putInt(2).putInt(0).put(data).putShort((short)0).array();
        assertEquals("成功", Console.exchange(new DataInputStream(new ByteArrayInputStream(reply)), out, 2, 2, "list"));
        assertArrayEquals(new byte[]{14,0,0,0,2,0,0,0,2,0,0,0,'l','i','s','t',0,0},out.toByteArray());
        Arrays.fill(reply,4,8,(byte)0xff);
        assertThrows(IOException.class, () -> Console.exchange(new DataInputStream(new ByteArrayInputStream(reply)), out,1,3,"test"));
    }
}
