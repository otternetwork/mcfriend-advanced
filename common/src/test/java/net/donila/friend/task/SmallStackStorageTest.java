package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A storage that takes smaller stacks than the item: what doesn't fit stays with him, nothing is lost or doubled. */
class SmallStackStorageTest {
    private static final int SMALL = 16;

    /** Both ways he puts things into a chest: spare blocks and the rest of the excess. */
    private interface PutsIn {
        ItemStack put(Container storage, ItemStack stack);
    }

    private static final List<PutsIn> WAYS = List.of(Blocks::inBoxN, Excess::inBoxN);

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
