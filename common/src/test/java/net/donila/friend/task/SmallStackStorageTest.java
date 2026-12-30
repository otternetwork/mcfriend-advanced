package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import net.donila.friend.GameBootstrap;
import net.donila.friend.box.Box;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A storage that takes smaller stacks than the item: what doesn't fit stays with him, nothing is lost or doubled. */
class SmallStackStorageTest {
    private static final int SMALL = 16;

    /** The ways he puts things into a chest: spare blocks and the rest of the excess, ore. */
    private interface PutsIn {
        ItemStack put(Container storage, ItemStack stack);
    }

    private static final List<PutsIn> WAYS = List.of(Excess::inBoxN, OreIntoChest::fromAbove);

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static Container storage(int slots) {
        return new SimpleContainer(slots) {
            @Override
            public int getMaxStackSize() {
                return SMALL;
            }
        };
    }

    private static int count(Container storage, Item item) {
        int total = 0;
        for (int slot = 0; slot < storage.getContainerSize(); slot++) {
            ItemStack there = storage.getItem(slot);
            total += there.is(item) ? there.getCount() : 0;
        }
        return total;
    }

    @Test
    void aWholeStackIsSpreadOverTheSlots() {
        for (PutsIn way : WAYS) {
            Container storage = storage(5);
            assertTrue(way.put(storage, new ItemStack(Items.DIRT, 64)).isEmpty());
            assertEquals(64, count(storage, Items.DIRT));
            assertEquals(SMALL, storage.getItem(0).getCount());
            assertTrue(storage.getItem(4).isEmpty());
        }
    }

    @Test
    void whatDoesNotFitStaysWithHim() {
        for (PutsIn way : WAYS) {
            Container storage = storage(2);
            assertEquals(64 - 2 * SMALL, way.put(storage, new ItemStack(Items.DIRT, 64)).getCount());
            assertEquals(2 * SMALL, count(storage, Items.DIRT));
        }
    }

    @Test
    void aStartedStackIsFilledOnlyToTheLimitOfTheStorage() {
        for (PutsIn way : WAYS) {
            Container storage = storage(2);
            storage.setItem(0, new ItemStack(Items.DIRT, 10));
            storage.setItem(1, new ItemStack(Items.COBBLESTONE, 3));
            assertEquals(14, way.put(storage, new ItemStack(Items.DIRT, 20)).getCount());
            assertEquals(SMALL, count(storage, Items.DIRT));
            assertEquals(3, count(storage, Items.COBBLESTONE));
        }
    }

    /** Its first slot is closed from above, the second is open there but refuses everything, the third takes. */
    private static final class SidedStorage extends SimpleContainer implements WorldlyContainer {
        private SidedStorage() {
            super(3);
        }

        @Override
        public int getMaxStackSize() {
            return SMALL;
        }

        @Override
        public int[] getSlotsForFace(Direction side) {
            return side == Direction.UP ? new int[]{1, 2} : new int[]{0};
        }

        @Override
        public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
            return slot == 2;
        }

        @Override
        public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            return true;
        }
    }

    @Test
    void oreGoesOnlyWhereAHopperAboveWouldPutIt() {
        Container storage = new SidedStorage();
        assertEquals(20 - SMALL, OreIntoChest.fromAbove(storage, new ItemStack(Items.RAW_IRON, 20)).getCount());
        assertTrue(storage.getItem(0).isEmpty());
        assertTrue(storage.getItem(1).isEmpty());
        assertEquals(SMALL, storage.getItem(2).getCount());
    }

    @Test
    void theStartedStackIsFilledBeforeAnEmptySlot() {
        for (PutsIn way : WAYS) {
            Container storage = storage(2);
            storage.setItem(1, new ItemStack(Items.RAW_IRON, 10));
            assertTrue(way.put(storage, new ItemStack(Items.RAW_IRON, 8)).isEmpty());
            assertEquals(SMALL, storage.getItem(1).getCount());
            assertEquals(2, storage.getItem(0).getCount());
        }
    }

    @Test
    void aStorageThatHandsOutCopiesLosesNothing() {
        for (PutsIn way : WAYS) {
            Container storage = new SimpleContainer(2) {
                @Override
                public ItemStack getItem(int slot) {
                    return super.getItem(slot).copy();
                }
            };
            storage.setItem(0, new ItemStack(Items.RAW_IRON, 10));
            assertTrue(way.put(storage, new ItemStack(Items.RAW_IRON, 8)).isEmpty());
            assertEquals(18, storage.getItem(0).getCount());
            assertTrue(storage.getItem(1).isEmpty());
        }
    }

    private static Container bag(Item... items) {
        Container bag = new SimpleContainer(27);
        for (int slot = 0; slot < items.length; slot++) {
            bag.setItem(slot, new ItemStack(items[slot], 20));
        }
        return bag;
    }

    private static Container full(Item item) {
        Container storage = storage(1);
        storage.setItem(0, new ItemStack(item, SMALL));
        return storage;
    }

    private static Container started(Item item) {
        Container storage = storage(1);
        storage.setItem(0, new ItemStack(item, SMALL - 1));
        return storage;
    }

    @Test
    void aFullChestWithSmallSlotsHasNoRoom() {
        Map<Item, Integer> ore = Map.of(Items.RAW_IRON, 20);
        assertFalse(OreIntoChest.placeExists(bag(Items.RAW_IRON), full(Items.RAW_IRON), ore));
        assertFalse(Blocks.placeExists(bag(Items.DIRT), full(Items.DIRT)));
        assertFalse(Excess.placeExists(full(Items.DIRT), List.of(new ItemStack(Items.DIRT, 20)), false));
        assertFalse(Grove.placeExists(bag(Items.OAK_SAPLING), full(Items.OAK_SAPLING)));
        assertFalse(Grove.placeExists(bag(), full(Items.OAK_SAPLING)));
        // Wood asks Box.room; which items are logs is told by tags, which are not loaded here.
        assertEquals(0, Box.room(full(Items.OAK_LOG), new ItemStack(Items.OAK_LOG, 20)));
    }

    @Test
    void theOtherChestStillHasRoom() {
        Map<Item, Integer> ore = Map.of(Items.RAW_IRON, 20);
        assertTrue(OreIntoChest.placeExists(bag(Items.RAW_IRON), started(Items.RAW_IRON), ore));
        assertTrue(Blocks.placeExists(bag(Items.DIRT), started(Items.DIRT)));
        assertTrue(Excess.placeExists(started(Items.DIRT), List.of(new ItemStack(Items.DIRT, 20)), false));
        assertTrue(Grove.placeExists(bag(Items.OAK_SAPLING), started(Items.OAK_SAPLING)));
        assertTrue(Grove.placeExists(bag(), started(Items.OAK_SAPLING)));
        assertEquals(1, Box.room(started(Items.OAK_LOG), new ItemStack(Items.OAK_LOG, 20)));
    }

    @Test
    void roomForOtherThingsIsNoRoomForHis() {
        assertFalse(Blocks.placeExists(bag(Items.DIRT), started(Items.COBBLESTONE)));
        assertFalse(Grove.placeExists(bag(Items.OAK_SAPLING), started(Items.BIRCH_SAPLING)));
    }

    @Test
    void oreAsksForRoomOnlyWhereItMayGo() {
        Container storage = new SidedStorage();
        Map<Item, Integer> ore = Map.of(Items.RAW_IRON, 20);
        assertTrue(OreIntoChest.placeExists(bag(Items.RAW_IRON), storage, ore));
        storage.setItem(2, new ItemStack(Items.RAW_IRON, SMALL));
        assertFalse(OreIntoChest.placeExists(bag(Items.RAW_IRON), storage, ore));
    }

    @Test
    void whatDoesNotFitDoesNotHoldBackTheRest() {
        Container bag = bag(Items.OAK_LOG, Items.BIRCH_LOG);
        Container storage = started(Items.BIRCH_LOG);
        assertEquals(1, Box.move(bag, storage, stack -> true, Integer.MAX_VALUE));
        assertEquals(20, count(bag, Items.OAK_LOG));
        assertEquals(19, count(bag, Items.BIRCH_LOG));
        assertEquals(SMALL, count(storage, Items.BIRCH_LOG));
    }

    @Test
    void aFurnaceGetsNoMoreThanItHolds() {
        Container furnace = storage(3);
        assertEquals(SMALL, Furnace.room(furnace, Furnace.ENTRANCE, Items.RAW_IRON));
        furnace.setItem(Furnace.ENTRANCE, new ItemStack(Items.RAW_IRON, 10));
        assertEquals(SMALL - 10, Furnace.room(furnace, Furnace.ENTRANCE, Items.RAW_IRON));
        assertEquals(1, Furnace.room(furnace, Furnace.FUEL, Items.LAVA_BUCKET));
    }

    @Test
    void aFurnaceWithAnEmptyBucketForFuelIsNotChosen() {
        Container furnace = storage(3);
        assertTrue(Furnace.takesFuel(furnace));
        furnace.setItem(Furnace.FUEL, new ItemStack(Items.BUCKET));
        assertFalse(Furnace.takesFuel(furnace));
    }

    @Test
    void theFireLeftByLavaIsEnoughForAFullBatchOf64() {
        assertTrue(Furnace.lastsFullBatch(20000));
        assertTrue(Furnace.lastsFullBatch(12800));
        assertFalse(Furnace.lastsFullBatch(12799));
    }

    @Test
    void aFullStorageTakesNothing() {
        for (PutsIn way : WAYS) {
            Container storage = storage(1);
            storage.setItem(0, new ItemStack(Items.DIRT, SMALL));
            assertEquals(20, way.put(storage, new ItemStack(Items.DIRT, 20)).getCount());
            assertEquals(SMALL, count(storage, Items.DIRT));
        }
    }
}
