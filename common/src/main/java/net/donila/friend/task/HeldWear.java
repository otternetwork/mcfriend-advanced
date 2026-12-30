package net.donila.friend.task;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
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

    /** Одно дело вещью, что лежит в мешке: сломалась - только звук, ведь частицы клиент взял бы у вещи в руке. */
    public static void wearInBag(ItemStack stack, LivingEntity who) {
        if (who.level() instanceof ServerLevel level) {
            // Вариант с LivingEntity есть только у NeoForge; без игрока - так на всех загрузчиках.
            stack.hurtAndBreak(1, level, (ServerPlayer)null, item -> breakSound(who));
        }
    }

    public static void wear(ItemStack stack, int amount, LivingEntity who, EquipmentSlot slot) {
        // Звук, частицы и BoryaEntity.onEquippedItemBroken зовёт сама игра.
        stack.hurtAndBreak(amount, who, slot);
    }

    private static void breakSound(LivingEntity who) {
        float pitch = 0.8F + who.getRandom().nextFloat() * 0.4F;
        who.level().playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.ITEM_BREAK, who.getSoundSource(), 0.8F, pitch);
    }
}
