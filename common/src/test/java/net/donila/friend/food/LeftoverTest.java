package net.donila.friend.food;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LeftoverTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void theDishNamedOnlyAsTheRemainderInRecipesComesBack() {
        // The honey bottle names its dish as the bowl foods of Farmer's Delight do.
        ItemStack left = Food.leftover(new ItemStack(Items.HONEY_BOTTLE));
        assertTrue(left.is(Items.GLASS_BOTTLE));
        assertEquals(1, left.getCount());
    }

    @Test
    void everyVanillaStewLeavesOneBowl() {
        for (Item stew : List.of(Items.MUSHROOM_STEW, Items.RABBIT_STEW, Items.BEETROOT_SOUP, Items.SUSPICIOUS_STEW)) {
            ItemStack left = Food.leftover(new ItemStack(stew));
            assertTrue(left.is(Items.BOWL), stew.toString());
            assertEquals(1, left.getCount(), stew.toString());
        }
    }

    @Test
    void foodWithoutADishLeavesNothing() {
        assertTrue(Food.leftover(new ItemStack(Items.BREAD)).isEmpty());
    }
}
