package net.donila.friend.entity;

import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

/** How armour wears from a hit, by the rules of the 1.20.1 player (Inventory.hurtArmor): other mobs' never does. */
final class ArmorWear {
    private ArmorWear() {
    }

    /** Durability each worn piece loses: a quarter of the damage, at least 1; no damage - no wear. */
    static int perPiece(float damage) {
        return damage <= 0.0F ? 0 : (int)Math.max(1.0F, damage / 4.0F);
    }

    /** Only armour wears (not a head or a pumpkin), and fire does nothing to what does not burn (netherite). */
    static boolean wears(ItemStack piece, boolean fire) {
        return piece.getItem() instanceof ArmorItem && !(fire && piece.getItem().isFireResistant());
    }
}
