package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.donila.friend.GameBootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The wood he puts away: the chest is chosen by the same numbers that are moved. */
class SpareTreeTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static ItemStack sticks(int count) {
        return new ItemStack(Items.STICK, count);
    }

    @Test
    void theSticksAndPlanksOfTheSetStayWithHim() {
        assertEquals(new SpareTree(20, 0, 0), SpareTree.over(20, 3, 2, true, true));
        assertEquals(new SpareTree(20, 5, 7), SpareTree.over(20, 8, 9, true, true));
        assertEquals(new SpareTree(0, 0, 0), SpareTree.over(0, 1, 1, true, true));
        assertEquals(new SpareTree(20, 3, 2), SpareTree.over(20, 3, 2, false, false));
    }

    @Test
    void aStartedStickStackIsNoReasonToGoWhenTheSticksStayWithHim() {
        SpareTree spare = SpareTree.over(20, 0, 2, true, true);
        assertTrue(spare.worthTrip());
        assertFalse(spare.gives(sticks(2)));
        SimpleContainer bag = new SimpleContainer(sticks(2));
        SimpleContainer chest = new SimpleContainer(sticks(10));
        assertEquals(0, spare.moveInto(bag, chest));
        assertEquals(2, bag.getItem(0).getCount());
    }

    @Test
    void spareSticksAreGivenAndMoved() {
        SpareTree spare = SpareTree.over(20, 0, 5, true, true);
        assertTrue(spare.gives(sticks(5)));
        SimpleContainer bag = new SimpleContainer(sticks(5));
        SimpleContainer chest = new SimpleContainer(sticks(10));
        assertEquals(3, spare.moveInto(bag, chest));
        assertEquals(2, bag.getItem(0).getCount());
        assertEquals(13, chest.getItem(0).getCount());
    }

    @Test
    void sticksAloneAreNoReasonToGo() {
        assertFalse(SpareTree.over(0, 3, 30, true, true).worthTrip());
    }
}
