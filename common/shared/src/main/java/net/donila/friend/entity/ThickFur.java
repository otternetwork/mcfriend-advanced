package net.donila.friend.entity;

import net.donila.friend.skills.BoryaSkills;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Навык «Толстая шерсть»: Боря получает на 20% меньше урона от того, от чего защищает и броня (удары, стрелы,
 * взрывы). Голод, падение, утопление, магия и /kill идут мимо брони (тег bypasses_armor) - мимо шерсти тоже.
 *
 * <p>У Serj-Kir 25%, у нас 20%: шерсть складывается с бронёй, щитом и уворотом от стрел, а Боря и так носит
 * незеритовую броню; 20% - чуть больше «Защиты IV» на одном предмете (16%).
 */
public final class ThickFur {
    static final float TAKEN = 0.8F;

    private ThickFur() {
    }

    /** Урон после шерсти. Без навыка - тот же. */
    static float damage(DamageSource source, float amount) {
        if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_ARMOR) || !BoryaSkills.thickFur()) {
            return amount;
        }

        return amount * TAKEN;
    }
}
