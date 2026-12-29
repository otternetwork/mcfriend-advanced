package net.donila.friend.task;

import net.donila.friend.entity.BoryaEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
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
        stack.hurtAndBreak(1, who, HeldWear::breakSound);
    }

    public static void wear(ItemStack stack, int amount, LivingEntity who, EquipmentSlot slot) {
        Item item = stack.getItem();
        boolean[] broke = new boolean[1];
        stack.hurtAndBreak(amount, who, wearer -> broke[0] = true);
        // Не в самом hurtAndBreak: там сломанная вещь ещё лежит в руке, и он считал бы её целой.
        if (broke[0]) {
            who.broadcastBreakEvent(slot);
            if (who instanceof BoryaEntity borya) {
                borya.brokeNow(item, slot);
            }
        }
    }

    private static void breakSound(LivingEntity who) {
        float pitch = 0.8F + who.getRandom().nextFloat() * 0.4F;
        who.level().playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.ITEM_BREAK, who.getSoundSource(), 0.8F, pitch);
    }
}
