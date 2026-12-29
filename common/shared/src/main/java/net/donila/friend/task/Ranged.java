package net.donila.friend.task;

import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.item.Enchantments;
import net.donila.friend.skills.FightProgress;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Дальний бой рядом с луком: арбалет из мешка (навык «Арбалет»), «Меткость» и уровень дальнего боя (Growth).
 * Стреляет Боря из арбалета так же, как из лука (Fight.shot): та же стрела и скорость, только заряжает дольше,
 * как ванильный арбалет. Лук, если он есть, по-прежнему берётся первым.
 *
 * <p>По мотивам Serj-Kir/mcfriend-remake {@code task/Fight.java}, {@code task/Снаряжение.java}.
 */
final class Ranged {
    static final int BOW_DRAW = 20;
    /** Как у ванильного арбалета: 25 тиков, «Быстрая перезарядка» - на 5 тиков меньше за уровень. */
    static final int CROSSBOW_DRAW = 25;
    /** «Меткость»: к базовому урону стрелы (2). С учётом скорости - примерно +1 урона за попадание. */
    static final double ACCURACY = 0.5;

    private Ranged() {
    }

    /** Арбалет, которым Боря умеет стрелять. */
    static boolean crossbow(ItemStack s) {
        return s.is(Items.CROSSBOW) && FightProgress.crossbow();
    }

    /** Лук или арбалет в руке: после боя его убирают в мешок. */
    static boolean weapon(ItemStack s) {
        return s.is(Items.BOW) || s.is(Items.CROSSBOW);
    }

    /** Сколько тиков натягивать или заряжать перед выстрелом. */
    static int draw(ItemStack weapon) {
        if (!weapon.is(Items.CROSSBOW)) {
            return BOW_DRAW;
        }

        int quick = Enchantments.levelN(weapon, net.minecraft.world.item.enchantment.Enchantments.QUICK_CHARGE);
        return Math.max(5, CROSSBOW_DRAW - 5 * quick);
    }

    static SoundEvent sound(ItemStack weapon) {
        return weapon.is(Items.CROSSBOW) ? SoundEvents.CROSSBOW_SHOOT : SoundEvents.ARROW_SHOOT;
    }

    /** Прибавка к базовому урону стрелы: «Меткость» и уровень дальнего боя. */
    static double arrowBonus(BoryaEntity who) {
        return (FightProgress.accuracy() ? ACCURACY : 0.0) + who.growth().arrowBonus();
    }
}
