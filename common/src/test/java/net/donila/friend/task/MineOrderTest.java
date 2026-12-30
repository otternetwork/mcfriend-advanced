package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.donila.friend.GameBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** MineOrderTask forgets the blocks it gave up on when the number of the order changes. */
class MineOrderTest {
    private static final UUID ASKER = new UUID(12L, 34L);
    private static final BlockPos CENTER = new BlockPos(-252, 64, 281);

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void theSameOrderAgainIsANewOrder() {
        MineOrder order = new MineOrder();
        assertTrue(order.start(ASKER, CENTER, Blocks.EMERALD_ORE, 16));
        int first = order.number();
        order.cancel();
        assertTrue(order.start(ASKER, CENTER, Blocks.EMERALD_ORE, 16));
        assertNotEquals(first, order.number());
    }

    @Test
    void anInterruptedOrderStaysTheSame() {
        MineOrder order = new MineOrder();
        assertTrue(order.start(ASKER, CENTER, Blocks.EMERALD_ORE, 16));
        int first = order.number();
        // The task starts with 0 as "no order yet".
        assertNotEquals(0, first);
        assertFalse(order.mined(15));
        order.waitingTool(true);
        order.waitingTool(false);
        assertEquals(first, order.number());
    }
}
