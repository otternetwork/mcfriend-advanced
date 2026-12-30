package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** No empty slot is not a full bag yet: he digs on while the most a block can drop fits on a started stack. */
class MineOreFitsTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** No empty slot: the given stack and a full stack of stone. */
    private static SimpleContainer bag(ItemStack first) {
        SimpleContainer bag = new SimpleContainer(2);
        bag.setItem(0, first);
        bag.setItem(1, new ItemStack(Items.STONE, 64));
        return bag;
    }

    private static final List<ItemStack> IRON = List.of(new ItemStack(Items.RAW_IRON));

    @Test
    void aStartedStackTakesTheOre() {
        assertTrue(HimselfIntoMine.allFit(bag(new ItemStack(Items.RAW_IRON, 1)), IRON));
    }

    @Test
    void theStackNeedsRoomForTheMostABlockCanDrop() {
        int last = 64 - HimselfIntoMine.MOST_DROPS;
        assertTrue(HimselfIntoMine.allFit(bag(new ItemStack(Items.RAW_IRON, last)), IRON));
        assertFalse(HimselfIntoMine.allFit(bag(new ItemStack(Items.RAW_IRON, last + 1)), IRON));
    }

    @Test
    void anotherOreDoesNotFit() {
        assertFalse(HimselfIntoMine.allFit(bag(new ItemStack(Items.COAL, 1)), IRON));
    }

    @Test
    void everyDropHasToFit() {
        List<ItemStack> both = List.of(new ItemStack(Items.RAW_IRON), new ItemStack(Items.DIAMOND));
        assertFalse(HimselfIntoMine.allFit(bag(new ItemStack(Items.RAW_IRON, 1)), both));
    }

    @Test
    void unknownDropsDoNotFit() {
        assertFalse(HimselfIntoMine.allFit(bag(new ItemStack(Items.RAW_IRON, 1)), List.of()));
    }
}
