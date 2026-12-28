package net.donila.friend.module.recovery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CorpseTransferTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** A body inventory that refuses the first write to one slot. */
    private static final class FailingInventory extends ArrayList<ItemStack> {
        private int failingSlot;

        private FailingInventory(List<ItemStack> stacks, int failingSlot) {
            super(stacks);
            this.failingSlot = failingSlot;
        }

        @Override
        public ItemStack set(int slot, ItemStack stack) {
            if (slot == failingSlot) {
                failingSlot = -1;
                throw new IllegalStateException("refused");
            }
            return super.set(slot, stack);
        }
    }

    private static List<ItemStack> mainInventory() {
        return new ArrayList<>(List.of(new ItemStack(Items.BREAD, 12), ItemStack.EMPTY,
            new ItemStack(Items.BREAD, 64), new ItemStack(Items.DIAMOND, 3)));
    }

    private static List<ItemStack> armor() {
        return new ArrayList<>(List.of(new ItemStack(Items.IRON_BOOTS), ItemStack.EMPTY));
    }

    private static void assertCounts(List<ItemStack> stacks, int... counts) {
        assertEquals(counts.length, stacks.size());
        for (int slot = 0; slot < counts.length; slot++) assertEquals(counts[slot], stacks.get(slot).getCount());
    }

    @Test
    void takesEverythingOnce() throws ReflectiveOperationException {
        List<ItemStack> main = mainInventory();
        List<ItemStack> armor = armor();
        int[] updates = {0};

        List<ItemStack> taken = CorpseTransfer.take(List.of(main, armor), () -> updates[0]++);

        assertCounts(taken, 12, 64, 3, 1);
        assertSame(Items.IRON_BOOTS, taken.get(3).getItem());
        assertCounts(main, 0, 0, 0, 0);
        assertCounts(armor, 0, 0);
        assertEquals(1, updates[0]);
        assertTrue(CorpseTransfer.take(List.of(main, armor), () -> updates[0]++).isEmpty());
        assertEquals(1, updates[0]);
    }

    @Test
    void failedWritePutsEverythingBack() {
        List<ItemStack> main = mainInventory();
        List<ItemStack> armor = new FailingInventory(armor(), 0);

        assertThrows(IllegalStateException.class, () -> CorpseTransfer.take(List.of(main, armor), () -> { }));

        assertCounts(main, 12, 0, 64, 3);
        assertCounts(armor, 1, 0);
        assertSame(Items.DIAMOND, main.get(3).getItem());
    }

    @Test
    void failedBodyUpdatePutsEverythingBack() {
        List<ItemStack> main = mainInventory();
        List<ItemStack> armor = armor();
        int[] updates = {0};

        assertThrows(ReflectiveOperationException.class, () -> CorpseTransfer.take(List.of(main, armor), () -> {
            if (updates[0]++ == 0) throw new ReflectiveOperationException("refused");
        }));

        assertCounts(main, 12, 0, 64, 3);
        assertCounts(armor, 1, 0);
        assertEquals(2, updates[0]);
    }
}
