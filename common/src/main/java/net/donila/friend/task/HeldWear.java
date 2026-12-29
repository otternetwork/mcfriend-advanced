package net.donila.friend.task;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Износ вещи, которой он работает. Сломалась - звук и частицы видны всем, а сам он узнаёт об этом сразу. */
public final class HeldWear {
    private HeldWear() {
    }

    /** Одно дело вещью из главной руки. */
    public static void wear(ItemStack stack, LivingEntity who) {
        wear(stack, 1, who, EquipmentSlot.MAINHAND);
    }

    public static void wear(ItemStack stack, int amount, LivingEntity who, EquipmentSlot slot) {
        // Звук, частицы и BoryaEntity.onEquippedItemBroken зовёт сама игра.
        stack.hurtAndBreak(amount, who, slot);
    }
}
