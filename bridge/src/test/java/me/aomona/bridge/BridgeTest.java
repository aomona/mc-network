package me.aomona.bridge;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.time.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class BridgeTest {
    @TempDir Path dir;
    static final class Time extends Clock {
        Instant now = Instant.EPOCH;
        public Instant instant() { return now; }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
    }
    @Test void oneTimeAndDurable() throws Exception {
        var file=dir.resolve("links.properties");
        var links=new Links(file,Clock.systemUTC());
        var id=UUID.randomUUID();
        var code=links.issue(id);
        assertTrue(code.matches("[0-9]{5}"));
        assertEquals(code,links.issue(id));
        assertFalse(links.allowed(id));
        assertTrue(links.redeem("a",code).startsWith("登録しました"));
        assertTrue(new Links(file,Clock.systemUTC()).allowed(id));
        assertTrue(links.redeem("b",code).contains("無効"));
        var other=UUID.randomUUID();
        assertTrue(links.redeem("a",links.issue(other)).contains("登録済み"));
        assertFalse(links.allowed(other));
    }
    @Test void expiryAndThrottle() throws Exception {
        var time=new Time();
        var links=new Links(dir.resolve("links"),time);
        var id=UUID.randomUUID();
        var code=links.issue(id);
        links.redeem("a","00000");
        assertTrue(links.redeem("a",code).contains("30秒"));
        time.now=time.now.plusSeconds(300);
        assertTrue(links.redeem("a",code).contains("無効"));
        assertFalse(links.allowed(id));
    }
    @Test void aliases() {
        assertEquals("creative_flat", Bridge.destination("c1",true));
        assertEquals("creative_seed", Bridge.destination("c2",true));
        assertEquals("survival", Bridge.destination("s1",true));
        assertEquals("lobby", Bridge.destination("hub",true));
        assertEquals("lobby", Bridge.destination("lobby",true));
        assertEquals("survival", Bridge.destination("hub",false));
    }
    @Test void noInjectedLines() { assertEquals("a b", Bridge.clean("a\nb")); }
}
