package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.Consumer;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Items put straight into a player's inventory: what he gives plus what stays in his bag is what he had. */
class HandOverTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** An inventory with room for this many items: it shrinks the stack passed in, as the player's one does. */
    private static final class Receiver implements Consumer<ItemStack> {
        private int room;
        private int got;

        private Receiver(int room) {
            this.room = room;
        }

        @Override
        public void accept(ItemStack stack) {
            int taken = Math.min(this.room, stack.getCount());
            stack.shrink(taken);
            this.room -= taken;
            this.got += taken;
        }
    }

    private static Container bag() {
        SimpleContainer bag = new SimpleContainer(4);
        bag.setItem(0, new ItemStack(Items.OAK_LOG, 30));
        bag.setItem(1, new ItemStack(Items.DIRT, 5));
        bag.setItem(3, new ItemStack(Items.OAK_LOG, 6));
        return bag;
    }

    private static int count(Container bag, Item item) {
        int total = 0;
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            ItemStack there = bag.getItem(slot);
            total += there.is(item) ? there.getCount() : 0;
        }
        return total;
    }

    private static void check(int room, int howMany, int expected) {
        Container bag = bag();
        Receiver receiver = new Receiver(room);
        assertEquals(expected, HandOver.fromBag(bag, stack -> stack.is(Items.OAK_LOG), howMany, receiver));
        assertEquals(expected, receiver.got);
        assertEquals(36 - expected, count(bag, Items.OAK_LOG));
        assertEquals(5, count(bag, Items.DIRT));
    }

    @Test
    void everythingFits() {
        check(100, Integer.MAX_VALUE, 36);
    }

    @Test
    void whatDoesNotFitStaysInTheBag() {
        check(10, Integer.MAX_VALUE, 10);
        check(32, Integer.MAX_VALUE, 32);
        check(0, Integer.MAX_VALUE, 0);
    }

    @Test
    void noMoreThanAsked() {
        check(100, 8, 8);
        check(100, 33, 33);
        check(3, 8, 3);
        check(100, 0, 0);
    }

    @Test
    void anItemKeepsItsDamageGivenOrNot() {
        Container bag = new SimpleContainer(2);
        ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);
        pickaxe.setDamageValue(7);
        bag.setItem(1, pickaxe);
        assertEquals(0, HandOver.fromBag(bag, stack -> true, 1, new Receiver(0)));
        assertTrue(bag.getItem(0).isEmpty());
        assertEquals(1, bag.getItem(1).getCount());
        assertEquals(7, bag.getItem(1).getDamageValue());

        assertEquals(1, HandOver.fromBag(bag, stack -> true, 1, stack -> {
            assertEquals(7, stack.getDamageValue());
            stack.shrink(1);
        }));
        assertTrue(bag.getItem(1).isEmpty());
    }
}
