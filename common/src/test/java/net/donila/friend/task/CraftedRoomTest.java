package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.donila.friend.GameBootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** In the mine he saws and crafts only when what he makes fits into his bag. */
class CraftedRoomTest {
    private static final int SLOTS = 3;

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** Logs in slot 0, the other slots full of stone. */
    private static SimpleContainer fullBag(int logs) {
        SimpleContainer bag = new SimpleContainer(SLOTS);
        bag.setItem(0, new ItemStack(Items.OAK_LOG, logs));
        bag.setItem(1, new ItemStack(Items.STONE, 64));
        bag.setItem(2, new ItemStack(Items.STONE, 64));
        return bag;
    }

    private static boolean room(SimpleContainer bag, int openSlots) {
        return OwnMine.roomForCrafted(bag, openSlots, new ItemStack(Items.OAK_PLANKS, 4), 0, 1);
    }

    @Test
    void aFullBagHasNoRoom() {
        assertFalse(room(fullBag(64), SLOTS));
        assertFalse(room(fullBag(2), SLOTS));
    }

    @Test
    void theLastLogFreesItsSlot() {
        assertTrue(room(fullBag(1), SLOTS));
    }

    @Test
    void aStartedPlankStackTakesThemOnlyWhenAllFit() {
        SimpleContainer bag = fullBag(64);
        bag.setItem(2, new ItemStack(Items.OAK_PLANKS, 60));
        assertTrue(room(bag, SLOTS));
        bag.setItem(2, new ItemStack(Items.OAK_PLANKS, 61));
        assertFalse(room(bag, SLOTS));
    }

    @Test
    void aSlotHeHasNotLearnedYetIsNoRoom() {
        SimpleContainer bag = fullBag(64);
        bag.setItem(2, ItemStack.EMPTY);
        assertTrue(room(bag, SLOTS));
        assertFalse(room(bag, 2));
        assertFalse(room(fullBag(1), 0));
    }
}
