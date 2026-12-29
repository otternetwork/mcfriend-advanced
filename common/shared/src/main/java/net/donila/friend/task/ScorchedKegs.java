package net.donila.friend.task;

import java.util.function.BooleanSupplier;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.platform.Platform;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

// Подожжённые бочки Scorched Guns для задачи «грохот» (Boom): порох (scguns:primed_powder_keg, сила взрыва 7) и нитро
// (scguns:primed_nitro_keg, сила 13; у динамита 4). Это отдельные сущности, не PrimedTnt, запал 40 тиков. Взрыв ранит на
// удвоенную силу, поэтому Боря замечает их дальше динамита и бежит дальше. Без мода ничего не делает.
final class ScorchedKegs {
    private static final String MOD = "scguns";
    /** Запал новой бочки, если мод не отдал оставшийся. */
    private static final int FUSE = 40;
    /** Дальше обычного динамита (Boom.FUSE_FAR) искать раз в столько тиков. */
    private static final int LOOK_EVERY = 5;
    private static final double POWDER_NOTICE = 16.0;
    private static final double NITRO_NOTICE = 28.0;
    /** Куда бежать: пары «не ближе - не дальше», по очереди, пока не найдётся земля; потом - как от динамита. */
    private static final double[][] POWDER_RUN = {{16.0, 22.0}};
    private static final double[][] NITRO_RUN = {{28.0, 34.0}, {20.0, 28.0}};
    private static final double[][] NONE = {};
    private static final BooleanSupplier LOADED = () -> Platform.get().isModLoaded(MOD);
    private static final OptionalMethod POWDER_FUSE =
        new OptionalMethod(LOADED, "top.ribs.scguns.entity.block.PrimedPowderKeg", "getFuse");
    private static final OptionalMethod NITRO_FUSE =
        new OptionalMethod(LOADED, "top.ribs.scguns.entity.block.PrimedNitroKeg", "getFuse");

    private ScorchedKegs() {
    }

    static boolean primed(Entity entity) {
        return entity.isAlive() && LOADED.getAsBoolean() && (powder(entity) || nitro(entity));
    }

    /** Тиков до взрыва; fallback - если это не бочка. */
    static int fuse(Entity entity, int fallback) {
        if (!powder(entity) && !nitro(entity)) {
            return fallback;
        }
        Object left = (nitro(entity) ? NITRO_FUSE : POWDER_FUSE).call(entity);
        return left instanceof Integer ticks ? ticks : FUSE;
    }

    /** Насколько далеко бежать; пусто - как от динамита. */
    static double[][] runFrom(Entity entity) {
        return nitro(entity) ? NITRO_RUN : powder(entity) ? POWDER_RUN : NONE;
    }

    /** Ближайшая горящая бочка, взрыв которой достанет до него; раз в LOOK_EVERY тиков, иначе null. */
    static Entity nearest(BoryaEntity who) {
        if (who.tickCount % LOOK_EVERY != 0 || !LOADED.getAsBoolean()) {
            return null;
        }
        Entity nearest = null;
        for (Entity candidate : who.level().getEntities(who, who.getBoundingBox().inflate(NITRO_NOTICE),
            entity -> primed(entity) && entity.distanceTo(who) <= (nitro(entity) ? NITRO_NOTICE : POWDER_NOTICE))) {
            if (nearest == null || candidate.distanceToSqr(who) < nearest.distanceToSqr(who)) {
                nearest = candidate;
            }
        }
        return nearest;
    }

    private static boolean powder(Entity entity) {
        return is(entity, "primed_powder_keg");
    }

    private static boolean nitro(Entity entity) {
        return is(entity, "primed_nitro_keg");
    }

    private static boolean is(Entity entity, String path) {
        if (entity == null) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return MOD.equals(id.getNamespace()) && path.equals(id.getPath());
    }
}
