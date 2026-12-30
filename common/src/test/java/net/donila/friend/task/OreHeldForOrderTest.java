package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Ore a craft order took or made stays with him; only the rest goes into the chest. */
class OreHeldForOrderTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static Map<Item, Integer> carried(CraftOrder order) {
        Map<Item, Integer> ore = new HashMap<>(Map.of(Items.RAW_COPPER, 10, Items.COAL, 3));
        OreIntoChest.holdBack(ore, order.toReturn());
        return ore;
    }

    @Test
    void withoutAnOrderAllOreIsCarried() {
        assertEquals(Map.of(Items.RAW_COPPER, 10, Items.COAL, 3), carried(new CraftOrder()));
    }

    @Test
    void fetchedAndMadeOreIsHeldBack() {
        CraftOrder order = new CraftOrder();
        order.fetched(Items.RAW_COPPER, 4);
        order.produced(Items.RAW_COPPER, 2);
        order.fetched(Items.COAL, 5);
        assertEquals(Map.of(Items.RAW_COPPER, 4), carried(order));
    }
}
