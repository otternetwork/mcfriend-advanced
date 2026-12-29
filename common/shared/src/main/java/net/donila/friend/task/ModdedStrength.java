package net.donila.friend.task;

import net.donila.friend.module.FriendModules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Slime;

/**
 * Насколько опасен моб другого мода, про которого Боря ничего не знает. Раньше все такие весили в {@link Confidence}
 * одинаково (50): и мелочь на 10 здоровья, и босс на 500. Здесь вес считается по здоровью и урону. На ванильных мобах
 * та же формула без запаса даёт почти табличные числа: зомби 6, паук 3, белый медведь 18, эндермен 28.
 *
 * <p>Теги {@code mcfriend:bosses}, {@code mcfriend:dangerous} и правила отдельных модов проверяются раньше и сильнее.
 * Выключатель - {@code bosses.byStrength}.
 */
final class ModdedStrength {
    static final String OPTION = "bosses.byStrength";
    /** С такого запаса здоровья враг из мода считается боссом, даже если мод не внёс его в тег боссов. */
    private static final double BOSS_HEALTH = 150.0;
    /** Урон, если моб его не объявил (стрелки и маги), и нижняя граница для тех, кто объявил меньше. */
    private static final double LEAST_DAMAGE = 3.0;
    /** Запас на яд, щиты и прочее, чего по здоровью и урону не видно. */
    private static final double CAUTION = 1.5;
    private static final double LEAST_WEIGHT = 8.0;
    /** Как у скелета с нужным навыком: к стрелку ещё надо подойти. */
    private static final double LEAST_RANGED_WEIGHT = 15.0;

    private ModdedStrength() {
    }

    /** Враг из мода, которого Боря оценивает по силе. Слизни и их потомки остаются на своём правиле по размеру. */
    static boolean judges(Mob mob) {
        return mob instanceof Enemy && !(mob instanceof Slime) && FriendModules.option(OPTION, true)
            && !"minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace());
    }

    static boolean boss(Mob mob) {
        return judges(mob) && mob.getMaxHealth() >= BOSS_HEALTH;
    }

    static double weight(Mob mob) {
        double damage = mob.getAttribute(Attributes.ATTACK_DAMAGE) == null
            ? LEAST_DAMAGE : Math.max(LEAST_DAMAGE, mob.getAttributeValue(Attributes.ATTACK_DAMAGE));
        double weight = mob.getMaxHealth() * damage / 10.0 * CAUTION;
        return Math.max(mob instanceof RangedAttackMob ? LEAST_RANGED_WEIGHT : LEAST_WEIGHT, weight);
    }
}
