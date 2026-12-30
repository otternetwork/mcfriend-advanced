package net.donila.friend.entity;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Где нарисовано тело лежащего. Свой размер у лежащего - кубик 0,2 у шеи, а тело ванильный рендер кладёт
 * на 2 блока вдоль {@code getBedOrientation()}: голова в ту сторону, ноги в обратную.
 */
public final class LyingBody {
    static final double LENGTH = 2.0;
    /** Половина ширины с руками. */
    static final double HALF_WIDTH = 0.45;
    /** Половина толщины по голове: ось тела лежит ровно на полу. */
    static final double HALF_THICKNESS = 0.25;

    private LyingBody() {
    }

    /** {@code standingEyes} - высота глаз стоя: от неё рендер отсчитывает сдвиг к ногам. */
    public static AABB box(Vec3 where, Direction headTo, double standingEyes) {
        double feet = 0.1 - standingEyes;
        double head = feet + LENGTH;
        double x = headTo.getStepX();
        double z = headTo.getStepZ();
        return new AABB(where.x + x * feet, where.y, where.z + z * feet, where.x + x * head, where.y, where.z + z * head)
            .inflate(Math.abs(z) * HALF_WIDTH, HALF_THICKNESS, Math.abs(x) * HALF_WIDTH);
    }

    /** Точка, где взгляд входит в тело, или null: мимо или дальше {@code reach}. */
    public static Vec3 hit(AABB body, Vec3 eyes, Vec3 look, double reach) {
        return body.contains(eyes) ? eyes : body.clip(eyes, eyes.add(look.scale(reach))).orElse(null);
    }
}
