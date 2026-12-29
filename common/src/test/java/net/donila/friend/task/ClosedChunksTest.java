package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ClosedChunksTest {
    private static final UUID OWNER = new UUID(1L, 1L);
    private static final UUID GUEST = new UUID(2L, 2L);
    private static final long HERE = ChunkPos.asLong(3, -4);
    private static final long THERE = ChunkPos.asLong(3, -5);

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static LongOpenHashSet chunks(long... keys) {
        return new LongOpenHashSet(keys);
    }

    /** One scan that saw HERE and THERE: open to the owner, HERE closed to the guest. */
    private static ClosedChunks ownerAndGuest() {
        ClosedChunks own = new ClosedChunks(chunks());
        own.judged(true, chunks(HERE, THERE), Map.of(OWNER, chunks(), GUEST, chunks(HERE)));
        return own;
    }

    @Test
    void everyPersonHasTheirOwnSetAndNothingStaysAfterTheSwap() {
        ClosedChunks own = ownerAndGuest();
        own.turnTo(GUEST);
        assertEquals(chunks(HERE), own.current());
        own.turnTo(OWNER);
        assertTrue(own.current().isEmpty());
        assertTrue(own.with(List.of()).isEmpty());
        own.turnTo(GUEST);
        assertEquals(chunks(HERE), own.with(List.of()));
    }

    @Test
    void knowsOnlyThePersonsOfTheLastScan() {
        ClosedChunks own = ownerAndGuest();
        assertTrue(own.knows(GUEST));
        assertFalse(own.knows(null));
        own.judged(true, chunks(HERE), Map.of(OWNER, chunks()));
        assertFalse(own.knows(GUEST));
    }

    @Test
    void aNewScanOpensAndClosesButKeepsWhatItDidNotSee() {
        ClosedChunks own = ownerAndGuest();
        own.turnTo(GUEST);
        own.judged(true, chunks(THERE), Map.of(GUEST, chunks(THERE)));
        assertEquals(chunks(HERE, THERE), own.current());
        own.judged(true, chunks(HERE, THERE), Map.of(GUEST, chunks()));
        assertTrue(own.current().isEmpty());
    }

    @Test
    void aFailedScanKeepsTheLastKnownState() {
        ClosedChunks own = ownerAndGuest();
        own.turnTo(GUEST);
        UUID stranger = new UUID(3L, 3L);
        own.notJudged(Set.of(GUEST, stranger));
        assertEquals(chunks(HERE), own.current());
        assertEquals(chunks(HERE), own.of(stranger));
        assertTrue(own.of(OWNER).isEmpty());
    }

    @Test
    void beforeTheFirstAnswerWhatWasClosedAroundIsClosedToAll() {
        ClosedChunks own = new ClosedChunks(chunks(HERE));
        assertTrue(own.matters());
        own.turnTo(OWNER);
        assertEquals(chunks(HERE), own.current());
        own.judged(false, chunks(HERE), Map.of(OWNER, chunks()));
        assertTrue(own.current().isEmpty());
        assertFalse(own.matters());
    }

    @Test
    void aTeleportIsFartherThanAWalkBetweenTwoScans() {
        ClosedChunks own = new ClosedChunks(chunks());
        own.askedAround(10, -3);
        assertFalse(own.movedFrom(12, -5, 2));
        assertTrue(own.movedFrom(10, -6, 2));
        assertTrue(own.movedFrom(7, -3, 2));
    }

    @Test
    void theNearestPlayerIsAPersonToo() {
        ClosedChunks own = new ClosedChunks(chunks());
        Map<UUID, LongSet> shut = new HashMap<>();
        shut.put(ColonyPerson.NEAREST, chunks(HERE));
        own.judged(true, chunks(HERE), shut);
        own.turnTo(ColonyPerson.NEAREST);
        assertEquals(chunks(HERE), own.current());
    }

    @Test
    void aChunkClosedToAnotherBoryaIsClosedInTheWorldButNotInHisOwnSet() {
        ClosedChunks own = ownerAndGuest();
        own.turnTo(OWNER);
        LongSet other = chunks(THERE);
        assertEquals(chunks(THERE), own.with(List.of(other)));
        assertTrue(own.current().isEmpty());
        own.turnTo(GUEST);
        LongSet both = own.with(List.of(other));
        assertEquals(chunks(HERE, THERE), both);
        assertSame(both, own.with(List.of(other)));
        assertEquals(chunks(HERE), own.with(List.of()));
    }

    @Test
    void aNewcomerStartsWithTheClosedChunksAroundHim() {
        long corner = ChunkPos.asLong(-16, 14);
        long outside = ChunkPos.asLong(-17, 14);
        assertEquals(chunks(corner), ClosedChunks.around(chunks(corner, outside), -10, 8, 6));
    }
}
