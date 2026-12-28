package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import net.donila.friend.GameBootstrap;
import net.donila.friend.box.FakeStorage;
import net.donila.friend.box.SlotStore;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.module.FriendModules;
import net.donila.friend.settings.SettingsFile;
import net.donila.friend.skills.CurrentSkills;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What a craft order counts in, takes from and puts back into a storage of a mod (drawers, a placed backpack). */
class CraftStockModStorageTest {
    private static final int DRAWER = 2048;
    /** General cells of the bag open in a new world. */
    private static final int OPEN_CELLS = 9;
    /** A storage that destroyed something is remembered by its place: every test takes its own. */
    private static int places;

    @BeforeAll
    static void startGame() throws ReflectiveOperationException {
        GameBootstrap.start();
        // Tools of other mods are told apart through the loader, which does not run here: that option is off.
        Properties options = new Properties();
        options.setProperty(ToolKind.ID, "false");
        for (Field field : FriendModules.class.getDeclaredFields()) {
            if (field.getType() == SettingsFile.class) {
                field.setAccessible(true);
                field.set(null, new SettingsFile(Path.of("no-settings-file.properties"), options));
            }
        }
    }

    @BeforeEach
    void newWorld() {
        CurrentSkills.newWorld();
    }

    private static BlockPos place() {
        return new BlockPos(places++, 64, 0);
    }

    private static Map<Item, Integer> stored(FakeStorage storage, Set<Item> unworn) {
        Map<Item, Integer> counts = new HashMap<>();
        CraftStock.addStored(counts, storage.at(place()), unworn);
        return counts;
    }

    private static int count(Container box, Item item) {
        int total = 0;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            total += box.getItem(slot).is(item) ? box.getItem(slot).getCount() : 0;
        }
        return total;
    }

    private static int take(FakeStorage storage, Container bag, Item item, int howMany) {
        return storage.at(place()).take(stack -> stack.is(item), howMany, new GeneralCells(bag));
    }

    @Test
    void countsMoreThanAStackAndAddsSlotsUp() {
        FakeStorage drawers = new FakeStorage(
            DRAWER, new ItemStack(Items.COBBLESTONE, 2000), new ItemStack(Items.COBBLESTONE, 5), ItemStack.EMPTY
        );
        assertEquals(Map.of(Items.COBBLESTONE, 2005), stored(drawers, Set.of()));
    }

    @Test
    void wornToolsAndClosedSlotsAreNoMaterial() {
        ItemStack worn = new ItemStack(Items.DIAMOND_PICKAXE);
        worn.setDamageValue(17);
        FakeStorage backpack = new FakeStorage(64, worn, new ItemStack(Items.BREAD, 7), new ItemStack(Items.STICK, 3));
        backpack.closedSlot = 1;
        assertEquals(Map.of(Items.STICK, 3), stored(backpack, Set.of(Items.DIAMOND_PICKAXE)));
    }

    @Test
    void hugeCountsDoNotOverflow() {
        ItemStack endless = new ItemStack(Items.IRON_INGOT, Integer.MAX_VALUE);
        FakeStorage storage = new FakeStorage(Integer.MAX_VALUE, endless, endless, endless);
        assertEquals(CraftStock.COUNTED, stored(storage, Set.of()).get(Items.IRON_INGOT));
    }

    @Test
    void oneInventoryBehindTwoBlocksIsOneStorage() {
        FakeStorage first = new FakeStorage(DRAWER, new ItemStack(Items.COBBLESTONE, 10));
        FakeStorage sameAgain = new FakeStorage(DRAWER, new ItemStack(Items.COBBLESTONE, 10));
        sameAgain.sharedInventory = first;
        FakeStorage equalButOther = new FakeStorage(DRAWER, new ItemStack(Items.COBBLESTONE, 10));
        BlockPos firstAt = place();
        BlockPos sameAt = place();
        BlockPos otherAt = place();
        BlockPos nothingAt = place();
        Map<BlockPos, SlotStore> world = Map.of(
            firstAt, first.at(firstAt), sameAt, sameAgain.at(sameAt), otherAt, equalButOther.at(otherAt)
        );
        assertEquals(
            List.of(firstAt, otherAt), CraftStock.once(List.of(firstAt, sameAt, nothingAt, otherAt), world::get)
        );
    }

    @Test
    void takesOnlyAsManyAsNeeded() {
        FakeStorage drawer = new FakeStorage(DRAWER, new ItemStack(Items.COBBLESTONE, 2000));
        BoryaSack bag = new BoryaSack();
        assertEquals(100, take(drawer, bag, Items.COBBLESTONE, 100));
        assertEquals(100, count(bag, Items.COBBLESTONE));
        assertEquals(1900, drawer.count(Items.COBBLESTONE));
    }

    @Test
    void fullBagLeavesTheRestInTheStorage() {
        FakeStorage drawer = new FakeStorage(DRAWER, new ItemStack(Items.COBBLESTONE, 2000));
        BoryaSack bag = new BoryaSack();
        bag.setItem(0, new ItemStack(Items.DIRT, 64));
        bag.setItem(1, new ItemStack(Items.COBBLESTONE, 60));
        int room = (OPEN_CELLS - 2) * 64 + 4;
        assertEquals(room, take(drawer, bag, Items.COBBLESTONE, 1000));
        assertEquals(60 + room, count(bag, Items.COBBLESTONE));
        assertEquals(2000 - room, drawer.count(Items.COBBLESTONE));
        assertEquals(0, take(drawer, bag, Items.COBBLESTONE, 1000));
        assertEquals(2000 - room, drawer.count(Items.COBBLESTONE));
    }

    @Test
    void onlyWhatWasReallyGivenCounts() {
        FakeStorage liar = new FakeStorage(DRAWER, new ItemStack(Items.IRON_INGOT, 64));
        liar.reallyGives = 10;
        BoryaSack bag = new BoryaSack();
        assertEquals(10, take(liar, bag, Items.IRON_INGOT, 64));
        assertEquals(10, count(bag, Items.IRON_INGOT));
        assertEquals(54, liar.count(Items.IRON_INGOT));
        assertEquals(0, take(liar, bag, Items.IRON_INGOT, 54));
        assertEquals(10, count(bag, Items.IRON_INGOT));
    }

    @Test
    void takenToolIsMaterialNotHisEquipment() {
        FakeStorage backpack = new FakeStorage(64, new ItemStack(Items.DIAMOND_PICKAXE));
        BoryaSack bag = new BoryaSack();
        assertEquals(1, take(backpack, bag, Items.DIAMOND_PICKAXE, 1));
        assertTrue(bag.getItem(BoryaSack.PICKAXE).isEmpty());
        assertEquals(1, CraftStock.stockSlots(bag).stream().filter(i -> bag.getItem(i).is(Items.DIAMOND_PICKAXE)).count());
    }

    @Test
    void lockedCellsOfTheBagAreNotOffered() {
        assertEquals(OPEN_CELLS, new GeneralCells(new BoryaSack()).getContainerSize());
    }

    @Test
    void putsBackOnlyWhatFits() {
        FakeStorage drawer = new FakeStorage(100, new ItemStack(Items.COBBLESTONE, 70), ItemStack.EMPTY);
        BoryaSack bag = new BoryaSack();
        bag.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        assertEquals(30, drawer.at(place()).putFrom(bag, stack -> stack.is(Items.COBBLESTONE), 64));
        assertEquals(34, count(bag, Items.COBBLESTONE));
        assertEquals(100, drawer.count(Items.COBBLESTONE));
    }

    @Test
    void storageThatSwallowsItemsGetsNoMoreThanOne() {
        FakeStorage swallowing = new FakeStorage(100, new ItemStack(Items.COBBLESTONE, 70));
        swallowing.swallows = true;
        SlotStore store = swallowing.at(place());
        BoryaSack bag = new BoryaSack();
        bag.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        store.putFrom(bag, stack -> stack.is(Items.COBBLESTONE), 64);
        assertEquals(63, count(bag, Items.COBBLESTONE));
        assertEquals(0, store.room(new ItemStack(Items.COBBLESTONE)));
        assertEquals(0, store.putFrom(bag, stack -> stack.is(Items.COBBLESTONE), 63));
        assertEquals(63, count(bag, Items.COBBLESTONE));
    }

    @Test
    void fullStorageWithAVoidUpgradeGetsNothing() {
        FakeStorage full = new FakeStorage(100, new ItemStack(Items.COBBLESTONE, 100));
        full.swallows = true;
        BoryaSack bag = new BoryaSack();
        bag.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        assertEquals(0, full.at(place()).putFrom(bag, stack -> stack.is(Items.COBBLESTONE), 64));
        assertEquals(64, count(bag, Items.COBBLESTONE));
    }

    /** 8 ingots ordered, 3 are his own in the bag, 5 lie in a drawer: taken ones are not his own a second time. */
    @Test
    void ingotsTakenFromAStorageAreNotCountedAsHisOwnToo() {
        FakeStorage drawer = new FakeStorage(DRAWER, new ItemStack(Items.IRON_INGOT, 5));
        BoryaSack bag = new BoryaSack();
        bag.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        CraftOrder order = new CraftOrder();
        assertTrue(order.start(null, "", Items.IRON_INGOT, 8));
        assertEquals(3, CraftOrderTask.spareInBag(Items.IRON_INGOT, Map.of(Items.IRON_INGOT, 3), order));

        order.made(take(drawer, bag, Items.IRON_INGOT, 5));
        int inBag = count(bag, Items.IRON_INGOT);
        assertEquals(8, inBag);
        assertEquals(3, order.left());
        assertEquals(3, CraftOrderTask.spareInBag(Items.IRON_INGOT, Map.of(Items.IRON_INGOT, inBag), order));
        assertTrue(stored(drawer, Set.of()).isEmpty());
    }

    @Test
    void whatWasPutBackIsNotOwedAnyMore() {
        CraftOrder order = new CraftOrder();
        order.fetched(Items.STICK, 8);
        order.produced(Items.STICK, 4);
        order.returned(Items.STICK, 10);
        assertEquals(Map.of(Items.STICK, 2), order.toReturn());
        order.returned(Items.STICK, 0);
        assertEquals(Map.of(Items.STICK, 2), order.toReturn());
        order.returned(Items.STICK, 2);
        assertFalse(order.toReturn().containsKey(Items.STICK));
    }
}
