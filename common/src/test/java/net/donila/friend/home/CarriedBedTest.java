package net.donila.friend.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.donila.friend.GameBootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The bed he puts down or stows is one real item: from the hand first, else from the bag, never out of nothing. */
class CarriedBedTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void theBedInTheHandGoesFirst() {
        ItemStack inHand = new ItemStack(Items.RED_BED);
        SimpleContainer bag = new SimpleContainer(3);
        bag.setItem(1, new ItemStack(Items.RED_BED));

        ItemStack bed = BoryaBed.takeOne(Items.RED_BED, inHand, bag);

        assertTrue(bed.is(Items.RED_BED));
        assertEquals(1, bed.getCount());
        assertTrue(inHand.isEmpty());
        assertEquals(1, bag.countItem(Items.RED_BED));
    }

    @Test
    void afterAFightTheBedComesOutOfTheBag() {
        ItemStack shield = new ItemStack(Items.SHIELD);
        SimpleContainer bag = new SimpleContainer(3);
        bag.setItem(0, new ItemStack(Items.BLUE_BED));
        bag.setItem(1, new ItemStack(Items.RED_BED));
        bag.setItem(2, new ItemStack(Items.RED_BED));

        ItemStack bed = BoryaBed.takeOne(Items.RED_BED, shield, bag);

        assertTrue(bed.is(Items.RED_BED));
        assertEquals(1, bed.getCount());
        assertEquals(1, shield.getCount());
        assertEquals(1, bag.countItem(Items.RED_BED));
        assertEquals(1, bag.countItem(Items.BLUE_BED));
    }

    @Test
    void withoutSuchABedThereIsNone() {
        ItemStack inHand = new ItemStack(Items.WHITE_BED);
        SimpleContainer bag = new SimpleContainer(3);
        bag.setItem(0, new ItemStack(Items.BLUE_BED));

        assertTrue(BoryaBed.takeOne(Items.RED_BED, inHand, bag).isEmpty());
        assertTrue(BoryaBed.takeOne(Items.RED_BED, ItemStack.EMPTY, new SimpleContainer(3)).isEmpty());
        assertEquals(1, inHand.getCount());
        assertEquals(1, bag.countItem(Items.BLUE_BED));
    }
}
