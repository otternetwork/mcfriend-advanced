package net.donila.friend.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.donila.friend.GameBootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ArmorWearTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void aPieceLosesAQuarterOfTheDamageButAtLeastOne() {
        assertEquals(0, ArmorWear.perPiece(0.0F));
        assertEquals(1, ArmorWear.perPiece(0.5F));
        assertEquals(1, ArmorWear.perPiece(7.9F));
        assertEquals(2, ArmorWear.perPiece(8.0F));
        assertEquals(10, ArmorWear.perPiece(43.0F));
    }

    @Test
    void onlyArmourWearsAndFireSparesNetherite() {
        assertTrue(ArmorWear.wears(new ItemStack(Items.IRON_HELMET), true));
        assertTrue(ArmorWear.wears(new ItemStack(Items.NETHERITE_HELMET), false));
        assertFalse(ArmorWear.wears(new ItemStack(Items.NETHERITE_HELMET), true));
        assertFalse(ArmorWear.wears(new ItemStack(Items.CARVED_PUMPKIN), false));
        assertFalse(ArmorWear.wears(ItemStack.EMPTY, false));
    }
}
