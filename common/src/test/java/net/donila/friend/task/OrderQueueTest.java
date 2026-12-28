package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import net.donila.friend.GameBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class OrderQueueTest {
    private static final UUID ASKER = new UUID(12L, 34L);
    private static final BlockPos CENTER = new BlockPos(-1200, -40, 3456);

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static OrderQueue twoOrders() {
        OrderQueue queue = new OrderQueue();
        assertTrue(queue.add(OrderQueue.CRAFT, Items.IRON_PICKAXE, 2, ASKER, "Alex", CENTER));
        assertTrue(queue.add(OrderQueue.MINE, Items.COBBLESTONE, 64, ASKER, "Alex", CENTER));
        return queue;
    }

    private static CompoundTag save(OrderQueue queue) {
        CompoundTag saved = new CompoundTag();
        queue.save(saved);
        return saved;
    }

    private static OrderQueue load(CompoundTag saved) {
        OrderQueue queue = new OrderQueue();
        queue.load(saved);
        return queue;
    }

    @Test
    void ordersComeBackInTheSameSequence() {
        List<OrderQueue.Entry> loaded = load(save(twoOrders())).entries();
        assertEquals(2, loaded.size());
        OrderQueue.Entry craft = loaded.get(0);
        assertEquals(OrderQueue.CRAFT, craft.kind());
        assertEquals("minecraft:iron_pickaxe", craft.item());
        assertEquals(2, craft.count());
        assertEquals(ASKER, craft.askedBy());
        assertEquals("Alex", craft.askedName());
        assertEquals(CENTER, craft.center());
        assertEquals(OrderQueue.MINE, loaded.get(1).kind());
        assertEquals("minecraft:cobblestone", loaded.get(1).item());
        assertEquals(64, loaded.get(1).count());
    }

    @Test
    void oldSaveWithoutAQueueClearsIt() {
        OrderQueue queue = twoOrders();
        queue.load(new CompoundTag());
        assertTrue(queue.isEmpty());
    }

    @Test
    void orderForAThingOfARemovedModIsSkipped() {
        CompoundTag saved = save(twoOrders());
        saved.getList(OrderQueue.SAVED, Tag.TAG_COMPOUND).getCompound(0).putString("Item", "removedmod:gadget");
        List<OrderQueue.Entry> loaded = load(saved).entries();
        assertEquals(1, loaded.size());
        assertEquals("minecraft:cobblestone", loaded.get(0).item());
    }

    @Test
    void fullQueueTakesNoMore() {
        OrderQueue queue = new OrderQueue();
        for (int i = 0; i < OrderQueue.MOST; i++) {
            assertTrue(queue.add(OrderQueue.CRAFT, Items.STICK, 1, ASKER, "Alex", CENTER));
        }
        assertTrue(queue.full());
        assertFalse(queue.add(OrderQueue.CRAFT, Items.STICK, 1, ASKER, "Alex", CENTER));
        assertEquals(OrderQueue.MOST, load(save(queue)).entries().size());
    }
}
