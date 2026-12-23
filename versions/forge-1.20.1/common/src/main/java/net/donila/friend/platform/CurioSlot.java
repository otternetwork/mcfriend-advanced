package net.donila.friend.platform;

import net.minecraft.world.item.ItemStack;

/**
 * One Curios slot of an entity: slot type ({@code "ring"}, {@code "necklace"}, ...), its number
 * within that type and what lies in it now (empty when free).
 */
public record CurioSlot(String type, int index, ItemStack stack) {
}
