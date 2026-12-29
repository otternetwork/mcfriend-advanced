package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ClosedChunksTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static LongOpenHashSet chunks(long... keys) {
        return new LongOpenHashSet(keys);
    }

    @Test
    void aChunkClosedToAnotherBoryaStaysClosedButNotInHisOwnSet() {
        long key = ChunkPos.asLong(3, -4);
        LongSet own = chunks();
        LongSet closed = chunks(key);
        ClosedChunks.judge(key, false, own, closed, List.of(chunks(), chunks(key)));
        assertTrue(closed.contains(key));
        assertFalse(own.contains(key));
    }

    @Test
    void aChunkOpenToEveryoneOpens() {
        long key = ChunkPos.asLong(3, -4);
        LongSet own = chunks();
        LongSet closed = chunks(key);
        ClosedChunks.judge(key, false, own, closed, List.of(chunks(ChunkPos.asLong(3, -5))));
        assertFalse(closed.contains(key));
    }

    @Test
    void aChunkClosedToHimIsClosedForAll() {
        long key = ChunkPos.asLong(-1, 0);
        LongSet own = chunks();
        LongSet closed = chunks();
        ClosedChunks.judge(key, true, own, closed, List.of());
        assertTrue(own.contains(key));
        assertTrue(closed.contains(key));
    }

    @Test
    void aNewcomerStartsWithTheClosedChunksAroundHim() {
        long corner = ChunkPos.asLong(-16, 14);
        long outside = ChunkPos.asLong(-17, 14);
        assertEquals(chunks(corner), ClosedChunks.around(chunks(corner, outside), -10, 8, 6));
    }
}
