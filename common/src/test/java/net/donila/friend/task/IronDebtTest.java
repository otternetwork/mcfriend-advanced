package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class IronDebtTest {
    @Test
    void ironThePlayerPutAwayIsNotCreatedAgain() {
        assertEquals(0, IronStock.compensation(IronStock.What.ORE, 0, 0));
        assertEquals(4, IronStock.compensation(IronStock.What.INGOT, 4, 0));
    }

    @Test
    void ironTakenBackFromThePlayerBecomesIngots() {
        assertEquals(6, IronStock.compensation(IronStock.What.ORE, 0, 6));
        assertEquals(5, IronStock.compensation(IronStock.What.INGOT, 3, 2));
    }

    @Test
    void fuelTakenBackGivesNoIron() {
        assertEquals(4, IronStock.compensation(IronStock.What.FUEL, 4, 3));
    }

    @Test
    void heKeepsTheFuelButNotTheIronItself() {
        GameBootstrap.start();
        List<ItemStack> coal = List.of(new ItemStack(Items.COAL, 3), new ItemStack(Items.COAL, 2));
        List<ItemStack> iron = List.of(new ItemStack(Items.RAW_IRON, 3));
        assertEquals(coal, IronStock.keeps(IronStock.What.FUEL, coal));
        assertTrue(IronStock.keeps(IronStock.What.ORE, iron).isEmpty());
        assertTrue(IronStock.keeps(IronStock.What.INGOT, iron).isEmpty());
    }
}
