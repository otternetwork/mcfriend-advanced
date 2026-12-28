package net.donila.friend.move;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class TrapZonesTest {
    @Test
    void claymoreHitsTheCellsInFrontOfIt() {
        BlockPos claymore = new BlockPos(10, 64, 10);
        LongSet expected = new LongOpenHashSet();
        expected.add(new BlockPos(10, 64, 9).asLong());
        expected.add(new BlockPos(10, 64, 8).asLong());
        assertEquals(expected, TrapZones.claymoreFront(claymore, Direction.NORTH, 3));
        assertTrue(TrapZones.claymoreFront(claymore, Direction.EAST, 5).contains(new BlockPos(14, 64, 10).asLong()));
        assertTrue(TrapZones.claymoreFront(claymore, Direction.EAST, 1).isEmpty());
    }
}
