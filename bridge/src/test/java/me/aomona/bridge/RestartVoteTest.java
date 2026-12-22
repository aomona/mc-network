package me.aomona.bridge;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static me.aomona.bridge.RestartVote.Action.*;

class RestartVoteTest {
    final UUID a = UUID.randomUUID(), b = UUID.randomUUID();
    final Set<UUID> both = Set.of(a,b);
    final RestartVote vote = new RestartVote("id","proxy",100);

    @Test void countdown() {
        assertEquals(NOTICE, vote.tick(100,both).action());
        assertEquals(NONE, vote.tick(101,both).action());
        assertEquals(NONE, vote.tick(339,both).action());
        assertEquals(NOTICE, vote.tick(340,both).action());
        assertEquals(NONE, vote.tick(341,both).action());
        assertEquals(NOTICE, vote.tick(370,both).action());
        assertEquals(NONE, vote.tick(399,both).action());
        assertEquals(TIME, vote.tick(400,both).action());
    }

    @Test void unanimity() {
        vote.tick(100,both);
        assertFalse(vote.vote("old",a));
        assertFalse(vote.vote("id",UUID.randomUUID()));
        assertTrue(vote.vote("id",a));
        assertFalse(vote.vote("id",a));
        assertEquals(NONE, vote.tick(120,both).action());
        assertTrue(vote.vote("id",b));
        assertEquals(AGREED, vote.tick(121,both).action());
    }

    @Test void onlineChanges() {
        vote.tick(100,Set.of(a));
        vote.vote("id",a);
        var update = vote.tick(110,both);
        assertEquals(Set.of(b), update.newcomers());
        assertEquals(NONE, update.action());
        vote.leave(a);
        vote.vote("id",b);
        assertEquals(NONE, vote.tick(111,both).action());
        assertEquals("1/2", vote.tally());
        assertEquals(AGREED, vote.tick(112,Set.of(b)).action());
    }

    @Test void noPlayers() { assertEquals(EMPTY, vote.tick(100,Set.of()).action()); }
}
