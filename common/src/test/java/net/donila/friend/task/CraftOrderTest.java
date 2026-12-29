package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.UUID;
import net.donila.friend.GameBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CraftOrderTest {
    private static final UUID ASKER = new UUID(12L, 34L);
    private static final BlockPos FURNACE = new BlockPos(-1200, -40, 3456);

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** 40 pickaxes ordered, 20 made, 15 handed out: 10 of them into a chest, 5 to the player. */
    private static CraftOrder halfDone() {
        CraftOrder order = new CraftOrder();
        assertTrue(order.start(ASKER, "Alex", Items.WOODEN_PICKAXE, 40));
        order.made(20);
        order.delivered(15);
        order.putAway(10);
        return order;
    }

    private static CompoundTag save(CraftOrder order) {
        CompoundTag saved = new CompoundTag();
        order.save(saved);
        return saved;
    }

    private static CraftOrder load(CompoundTag saved) {
        CraftOrder order = new CraftOrder();
        order.load(saved);
        return order;
    }

    @Test
    void progressComesBackAfterARestart() {
        CraftOrder loaded = load(save(halfDone()));
        assertTrue(loaded.active());
        assertEquals(Items.WOODEN_PICKAXE, loaded.item());
        assertEquals(40, loaded.count());
        assertEquals(20, loaded.made());
        assertEquals(20, loaded.left());
        assertEquals(15, loaded.delivered());
        assertEquals(5, loaded.undelivered());
        assertEquals(10, loaded.putAway());
        assertEquals(ASKER, loaded.askedBy());
        assertEquals("Alex", loaded.askedName());
    }

    @Test
    void waitingAndTheFurnaceComeBackAfterARestart() {
        CraftOrder order = halfDone();
        order.waitFor(Items.DIAMOND, 3);
        order.furnace(FURNACE, Items.IRON_INGOT, 8, 2);
        CraftOrder loaded = load(save(order));
        assertTrue(loaded.waiting());
        assertEquals(Items.DIAMOND, loaded.waitFor());
        assertEquals(3, loaded.waitCount());
        assertEquals(FURNACE, loaded.furnace());
        assertEquals(Items.IRON_INGOT, loaded.furnaceItem());
        assertEquals(8, loaded.furnaceCount());
        assertEquals(2, loaded.furnaceMade());
    }

    @Test
    void oldSaveWithoutFurnaceMadeCountsOneFromOne() {
        CraftOrder order = halfDone();
        order.furnace(FURNACE, Items.IRON_INGOT, 8, 2);
        CompoundTag saved = save(order);
        saved.getCompound(CraftOrder.SAVED).remove("FurnaceMade");
        CraftOrder loaded = load(saved);
        assertEquals(8, loaded.furnaceCount());
        assertEquals(1, loaded.furnaceMade());
    }

    @Test
    void oldSaveWithoutPutAwayStartsItAtZero() {
        CompoundTag saved = save(halfDone());
        saved.getCompound(CraftOrder.SAVED).remove("PutAway");
        CraftOrder loaded = load(saved);
        assertEquals(15, loaded.delivered());
        assertEquals(0, loaded.putAway());
    }

    @Test
    void putAwayIsNeverMoreThanDeliveredOrBelowZero() {
        CompoundTag saved = save(halfDone());
        saved.getCompound(CraftOrder.SAVED).putInt("PutAway", 1000);
        assertEquals(15, load(saved).putAway());
        saved.getCompound(CraftOrder.SAVED).putInt("PutAway", -5);
        assertEquals(0, load(saved).putAway());
    }

    @Test
    void newOrderDoesNotTakeOverPutAway() {
        CraftOrder order = halfDone();
        assertTrue(order.start(ASKER, "Alex", Items.WOODEN_PICKAXE, 5));
        assertEquals(0, order.putAway());
        assertEquals(0, order.made());
        assertEquals(0, order.delivered());
    }

    /** Ingots in the bag count for the order, but not the ones this order has already made and not handed out. */
    @Test
    void orderedThingInTheBagCountsWithoutWhatTheOrderMade() {
        CraftOrder order = new CraftOrder();
        assertTrue(order.start(ASKER, "Alex", Items.IRON_INGOT, 8));
        assertEquals(0, CraftOrderTask.spareInBag(Items.IRON_INGOT, Map.of(), order));
        assertEquals(3, CraftOrderTask.spareInBag(Items.IRON_INGOT, Map.of(Items.IRON_INGOT, 3), order));
        order.made(5);
        assertEquals(3, CraftOrderTask.spareInBag(Items.IRON_INGOT, Map.of(Items.IRON_INGOT, 8), order));
        assertEquals(0, CraftOrderTask.spareInBag(Items.IRON_INGOT, Map.of(Items.IRON_INGOT, 4), order));
        order.delivered(5);
        assertEquals(3, CraftOrderTask.spareInBag(Items.IRON_INGOT, Map.of(Items.IRON_INGOT, 3), order));
    }

    @Test
    void hisOwnToolIsNotHandedOutForAnOrder() {
        CraftOrder order = new CraftOrder();
        assertTrue(order.start(ASKER, "Alex", Items.IRON_PICKAXE, 1));
        assertEquals(0, CraftOrderTask.spareInBag(Items.IRON_PICKAXE, Map.of(Items.IRON_PICKAXE, 1), order));
    }

    @Test
    void finishedOrderIsNotSaved() {
        CraftOrder order = halfDone();
        order.made(20);
        order.delivered(25);
        assertFalse(order.active());
        assertFalse(save(order).contains(CraftOrder.SAVED));
    }

    @Test
    void orderForAThingOfARemovedModIsDropped() {
        CompoundTag saved = save(halfDone());
        saved.getCompound(CraftOrder.SAVED).putString("Item", "removedmod:gadget");
        CraftOrder loaded = load(saved);
        assertFalse(loaded.active());
        assertEquals(0, loaded.putAway());
    }

    @Test
    void cancelledOrderRemembersItsFurnaceOnce() {
        CraftOrder order = halfDone();
        order.furnace(FURNACE, Items.IRON_INGOT, 8, 2);
        order.cancelled();
        assertFalse(order.active());
        assertNull(order.furnace());
        assertEquals(FURNACE, order.backFurnace());
        assertEquals(Items.IRON_INGOT, order.backFurnaceItem());
        assertEquals(8, order.backFurnaceCount());
        assertEquals(2, order.backFurnaceMade());
        order.backFurnaceDone();
        assertNull(order.backFurnace());
        assertEquals(Items.AIR, order.backFurnaceItem());
    }
}
