package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.donila.friend.GameBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** After a blast a plant he pays one seed for goes back just planted, not ripe. */
class RepairedPlantTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void ripeCocoaGoesBackYoungOnTheSameSide() {
        BlockState ripe = Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.AGE, 2)
            .setValue(CocoaBlock.FACING, Direction.EAST);
        BlockState back = HomeRepair.fillState(ripe);
        assertEquals(0, back.getValue(CocoaBlock.AGE));
        assertEquals(Direction.EAST, back.getValue(CocoaBlock.FACING));
    }

    @Test
    void ripePitcherCropGoesBackAsOneYoungBlock() {
        BlockState back = HomeRepair.fillState(Blocks.PITCHER_CROP.defaultBlockState().setValue(PitcherCropBlock.AGE, 4));
        assertEquals(0, back.getValue(PitcherCropBlock.AGE));
        assertNull(HomeRepair.otherPart(BlockPos.ZERO, back));
    }

    @Test
    void otherBlocksStayAsTheyWere() {
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState();
        assertSame(planks, HomeRepair.fillState(planks));
    }
}
