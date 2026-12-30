package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Raw copper is ore like the rest: he puts it away, and a chest with copper is an ore chest. */
class RawCopperTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void rawCopperIsOre() {
        assertTrue(Underground.ore2(new ItemStack(Items.RAW_COPPER)));
    }

    @Test
    void aChestWithCopperIsAnOreChest() {
        SimpleContainer chest = new SimpleContainer(1);
        chest.setItem(0, new ItemStack(Items.RAW_COPPER, 5));
        assertEquals(1, OreIntoChest.genus(chest, Map.of(Items.RAW_IRON, 1)));
        assertEquals(0, OreIntoChest.genus(chest, Map.of(Items.RAW_COPPER, 1)));
    }
}
