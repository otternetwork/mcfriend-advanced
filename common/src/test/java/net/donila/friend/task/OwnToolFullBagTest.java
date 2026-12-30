package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** With a full bag he neither saws nor goes chopping for his own tools, and a failed try is not repeated at once. */
class OwnToolFullBagTest {
    private static final int SLOTS = 3;

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** The given stack in slot 0, the other slots full of stone. */
    private static SimpleContainer fullBag(ItemStack first) {
        SimpleContainer bag = new SimpleContainer(SLOTS);
        bag.setItem(0, first);
        bag.setItem(1, new ItemStack(Items.STONE, 64));
        bag.setItem(2, new ItemStack(Items.STONE, 64));
        return bag;
    }

    // Item tags (WoodenThings.log, plank) are only filled in a running game.
    private static boolean log(ItemStack stack) {
        return stack.is(Items.OAK_LOG);
    }

    private static boolean plank(ItemStack stack) {
        return stack.is(Items.OAK_PLANKS) || stack.is(Items.BIRCH_PLANKS);
    }

    private static boolean sticksFit(SimpleContainer bag, int openSlots) {
        return OwnMine.roomAfterTaking(bag, openSlots, new ItemStack(Items.STICK, 4), OwnToolFullBagTest::plank, 2);
    }

    private static boolean tripFits(SimpleContainer bag, int openSlots) {
        return MakesThings.tripFits(bag, openSlots, OwnToolFullBagTest::log, OwnToolFullBagTest::plank);
    }

    private static WoodenThings.Product wooden(WoodenThings.Thing thing) {
        return new WoodenThings.Order(thing, WoodenThings.Tier.TREE);
    }

    private static WoodenThings.Product stone(WoodenThings.Thing thing) {
        return new WoodenThings.Order(thing, WoodenThings.Tier.STONE);
    }

    @Test
    void sticksFitOnlyWhenThePlanksFreeTheirSlot() {
        assertFalse(sticksFit(fullBag(new ItemStack(Items.OAK_PLANKS, 5)), SLOTS));
        assertTrue(sticksFit(fullBag(new ItemStack(Items.OAK_PLANKS, 2)), SLOTS));
    }

    @Test
    void planksFromTwoStacksFreeTheFirstSlot() {
        SimpleContainer bag = fullBag(new ItemStack(Items.OAK_PLANKS, 1));
        bag.setItem(1, new ItemStack(Items.BIRCH_PLANKS, 10));
        assertTrue(sticksFit(bag, SLOTS));
    }

    @Test
    void sticksFitIntoAStartedStackOrAFreeOpenSlot() {
        SimpleContainer bag = fullBag(new ItemStack(Items.OAK_PLANKS, 5));
        bag.setItem(2, new ItemStack(Items.STICK, 60));
        assertTrue(sticksFit(bag, SLOTS));
        bag.setItem(2, new ItemStack(Items.STICK, 61));
        assertFalse(sticksFit(bag, SLOTS));
        bag.setItem(2, ItemStack.EMPTY);
        assertTrue(sticksFit(bag, SLOTS));
        assertFalse(sticksFit(bag, 2));
    }

    @Test
    void duringThePauseOnlyThingsWithReadyWoodAreMade() {
        WoodenThings.Product axe = wooden(WoodenThings.Thing.AXE);
        WoodenThings.Product pickaxe = stone(WoodenThings.Thing.PICKAXE);
        WoodenThings.Product helmet = IronThings.ArmorPiece.HELMET;
        WoodenThings.Product shield = IronThings.ArmorPiece.SHIELD;
        List<WoodenThings.Product> all = List.of(axe, pickaxe, helmet, shield);
        assertEquals(List.of(helmet), MakesThings.withoutSawing(all, axe, 0, 0));
        assertEquals(List.of(pickaxe, helmet), MakesThings.withoutSawing(all, axe, 0, 2));
        assertEquals(List.of(pickaxe, helmet, shield), MakesThings.withoutSawing(all, axe, 6, 2));
    }

    @Test
    void theSameWoodIsNotCountedTwice() {
        WoodenThings.Product axe = stone(WoodenThings.Thing.AXE);
        WoodenThings.Product pickaxe = stone(WoodenThings.Thing.PICKAXE);
        assertEquals(List.of(axe), MakesThings.withoutSawing(List.of(axe, pickaxe), null, 0, 3));
    }

    @Test
    void withoutATableAndPlanksForItNothingIsMade() {
        List<WoodenThings.Product> all = List.of(stone(WoodenThings.Thing.PICKAXE), IronThings.ArmorPiece.HELMET);
        assertTrue(MakesThings.withoutSawing(all, null, -1, 10).isEmpty());
        assertEquals(all, MakesThings.withoutSawing(all, null, 0, 10));
    }

    @Test
    void heGoesChoppingOnlyWithRoomForLogsAndPlanks() {
        assertFalse(tripFits(fullBag(new ItemStack(Items.STONE, 64)), SLOTS));
        assertFalse(tripFits(fullBag(new ItemStack(Items.OAK_LOG, 1)), SLOTS));
        SimpleContainer bag = fullBag(new ItemStack(Items.OAK_LOG, 1));
        bag.setItem(1, new ItemStack(Items.OAK_PLANKS, 2));
        assertTrue(tripFits(bag, SLOTS));
        assertTrue(tripFits(fullBag(ItemStack.EMPTY), SLOTS));
        assertFalse(tripFits(fullBag(ItemStack.EMPTY), 0));
    }
}
