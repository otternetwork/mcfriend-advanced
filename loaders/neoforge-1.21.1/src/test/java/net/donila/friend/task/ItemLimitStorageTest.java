package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.donila.friend.GameBootstrap;
import net.donila.friend.box.Box;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A storage with a smaller limit for one item only (there is no such limit on 1.20.1): its setItem cuts off whatever
 * is above it, so he must not put more in.
 */
class ItemLimitStorageTest {
    private static final int FEW = 4;

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static Container storage(int slots) {
        return new SimpleContainer(slots) {
            @Override
            public int getMaxStackSize(ItemStack stack) {
                return stack.is(Items.DIRT) ? FEW : super.getMaxStackSize(stack);
            }
        };
    }

    private static int dirt(Container storage) {
        return Box.count(storage, stack -> stack.is(Items.DIRT));
    }

    @Test
    void whatIsAboveTheLimitOfTheItemStaysInTheBag() {
        Container storage = storage(2);
        SimpleContainer bag = new SimpleContainer(new ItemStack(Items.DIRT, 10));
        assertEquals(2 * FEW, Box.move(bag, storage, stack -> true, 10));
        assertEquals(2 * FEW, dirt(storage));
        assertEquals(10 - 2 * FEW, dirt(bag));
    }

    @Test
    void tidyingAChestLosesNothing() {
        Container storage = storage(3);
        storage.setItem(0, new ItemStack(Items.DIRT, 1));
        storage.setItem(1, new ItemStack(Items.DIRT, 1));
        storage.setItem(2, new ItemStack(Items.DIRT, 3));
        assertEquals(1, HouseWalk.compact(storage, true));
        assertEquals(5, dirt(storage));
    }
}
