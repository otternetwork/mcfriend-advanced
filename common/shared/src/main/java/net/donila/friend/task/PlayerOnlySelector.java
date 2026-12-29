package net.donila.friend.task;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

/**
 * Borya is offered to other mods' "target the nearest player" goals and checked with the goal's own
 * TargetingConditions. A mod's selector may cast the candidate to Player and throw on Borya
 * (Scorched Guns, Sollarix #298). Such a goal is remembered for its mob class and stops considering
 * Borya: the mob ignores him, the way the mod's attack code (which may cast its target too) expects.
 * The mob class is part of the key because the goal class alone is usually vanilla
 * NearestAttackableTargetGoal, shared with every normal mob.
 */
public final class PlayerOnlySelector {
    /** Mob class -> goal classes whose selector failed on Borya for that mob class. */
    private static final Map<Class<?>, Set<Class<?>>> SKIPPED_GOALS = new ConcurrentHashMap<>();

    private PlayerOnlySelector() {
    }

    public static boolean skipped(Mob mob, Object goal) {
        Set<Class<?>> skippedGoals = SKIPPED_GOALS.get(mob.getClass());
        return skippedGoals != null && skippedGoals.contains(goal.getClass());
    }

    /** Nearest Borya the goal's conditions accept, or null; null also when the goal's selector fails on Borya. */
    public static BoryaEntity nearestBorya(Mob mob, Object goal, List<BoryaEntity> boryas,
                                           TargetingConditions conditions, double x, double y, double z) {
        if (skipped(mob, goal)) {
            return null;
        }

        try {
            return mob.level().getNearestEntity(boryas, conditions, mob, x, y, z);
        } catch (RuntimeException failure) {
            skip(mob, goal, failure);
            return null;
        }
    }

    private static void skip(Mob mob, Object goal, RuntimeException failure) {
        Set<Class<?>> skippedGoals =
            SKIPPED_GOALS.computeIfAbsent(mob.getClass(), mobClass -> ConcurrentHashMap.newKeySet());
        if (skippedGoals.add(goal.getClass())) {
            McFriend.LOGGER.warn("Target goal {} of {} fails on Borya ({}); this mob type will not target him",
                goal.getClass().getName(), mob.getClass().getName(), failure.toString());
        }
    }
}
