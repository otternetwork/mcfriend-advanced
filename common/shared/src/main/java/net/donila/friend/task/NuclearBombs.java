package net.donila.friend.task;

import java.lang.reflect.Method;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;

// Ядерные взрывы Alex's Caves для задачи «грохот» (Boom). Горящая ядерная бомба (сущность alexscaves:nuclear_bomb,
// 300 тиков до взрыва) и сработавший нуклипер (alexscaves:nucleeper, ядерный крипер - не Creeper, обычный Monster)
// для Бори - тот же горящий динамит, только замечает он их дальше и бежит дальше: взрыв бомбы сносит всё на ~45 блоков
// и ранит на ~67, нуклипера - на ~15 и ~22 (заряженного - как бомба). Поставленный блок бомбы - как поставленный
// динамит. Сущности узнаются по id типа, время до взрыва и «сработал» читаются отражением; если методов нет - одна
// строка в лог, бомба считается горящей с полным запалом, нуклипер - не сработавшим. Без мода ничего не делает.
// Выключатель alexsCaves=false.
public final class NuclearBombs {
    public static final String ID = "alexsCaves";
    private static final String MOD = "alexscaves";
    private static final String BOMB = "nuclear_bomb";
    private static final String NUCLEEPER = "nucleeper";
    /** NuclearBombEntity.MAX_TIME: тиков от поджога до взрыва. */
    private static final int BOMB_FUSE = 300;
    /** Сработавший нуклипер взрывается быстро: бежать сразу, как от динамита, которому осталось меньше двух секунд. */
    private static final int NUCLEEPER_FUSE = 40;
    /** Горящую бомбу он слышит (сирена) и видит дальше динамита. */
    static final double NOTICE = 64.0;
    /** Искать дальние бомбы раз в столько тиков: поиск по 64 блокам вокруг дороже обычного. */
    private static final int LOOK_EVERY = 10;
    /** Куда бежать от бомбы: пары «не ближе - не дальше» от неё, по очереди, пока не найдётся земля. */
    private static final double[][] BOMB_RUN = {{72.0, 88.0}, {56.0, 72.0}, {40.0, 56.0}};
    /** От нуклипера - дальше, чем от динамита (15-20 блоков), но меньше бомбы. */
    private static final double[][] NUCLEEPER_RUN = {{24.0, 32.0}};
    private static final double[][] NONE = {};
    private static final Getter BOMB_TIME = new Getter("NuclearBombEntity.getTime", "getTime");
    private static final Getter TRIGGERED = new Getter("NucleeperEntity.isTriggered", "isTriggered");
    private static final Getter EXPLODING = new Getter("NucleeperEntity.isExploding", "isExploding");

    private NuclearBombs() {
    }

    public static void register() {
        FriendModules.define(ID, "true");
    }

    private static boolean on() {
        return Platform.get().isModLoaded(MOD) && FriendModules.option(ID, true);
    }

    /** Горящая ядерная бомба или сработавший нуклипер. */
    static boolean primed(Entity entity) {
        if (!entity.isAlive() || !on()) {
            return false;
        }
        if (bomb(entity)) {
            return true;
        }
        return nucleeper(entity)
            && (Boolean.TRUE.equals(TRIGGERED.get(entity)) || Boolean.TRUE.equals(EXPLODING.get(entity)));
    }

    /** Тиков до взрыва; fallback - если это не ядерный заряд. */
    static int fuse(Entity entity, int fallback) {
        if (bomb(entity)) {
            Object time = BOMB_TIME.get(entity);
            return time instanceof Integer burnt ? Math.max(0, BOMB_FUSE - burnt) : BOMB_FUSE;
        }
        return nucleeper(entity) ? NUCLEEPER_FUSE : fallback;
    }

    /** Сколько тиков бежать: до самого взрыва, но не меньше обычного. */
    static int runTicks(Entity entity, int usual) {
        return bomb(entity) ? Math.max(usual, fuse(entity, usual)) : usual;
    }

    /** Насколько далеко бежать: пары «не ближе - не дальше»; пусто - как от динамита. */
    static double[][] runFrom(Entity entity) {
        if (bomb(entity)) {
            return BOMB_RUN;
        }
        return nucleeper(entity) ? NUCLEEPER_RUN : NONE;
    }

    /** Ближайший ядерный заряд в NOTICE блоках (дальше обычного динамита); раз в LOOK_EVERY тиков, иначе null. */
    static Entity nearest(BoryaEntity who) {
        if (who.tickCount % LOOK_EVERY != 0 || !on()) {
            return null;
        }
        Entity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Entity candidate : who.level().getEntities(who, who.getBoundingBox().inflate(NOTICE),
            entity -> primed(entity) && entity.distanceTo(who) <= NOTICE)) {
            double distance = candidate.distanceToSqr(who);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = candidate;
            }
        }
        return nearest;
    }

    /** Поставленный, ещё не подожжённый блок ядерной бомбы. */
    static boolean bombBlock(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return MOD.equals(id.getNamespace()) && BOMB.equals(id.getPath()) && on();
    }

    private static boolean bomb(Entity entity) {
        return is(entity, BOMB);
    }

    private static boolean nucleeper(Entity entity) {
        return is(entity, NUCLEEPER);
    }

    private static boolean is(Entity entity, String path) {
        if (entity == null) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return MOD.equals(id.getNamespace()) && path.equals(id.getPath());
    }

    /** Метод без аргументов у сущности мода, найденный по первой встрече; после сбоя - null навсегда. */
    private static final class Getter {
        private final String what;
        private final String name;
        private Method method;
        private boolean broken;

        private Getter(String what, String name) {
            this.what = what;
            this.name = name;
        }

        private Object get(Entity entity) {
            if (this.broken) {
                return null;
            }
            try {
                Method found = this.method;
                if (found == null || !found.getDeclaringClass().isInstance(entity)) {
                    found = entity.getClass().getMethod(this.name);
                    this.method = found;
                }
                return found.invoke(entity);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                this.broken = true;
                McFriend.LOGGER.warn("Alex's Caves: {} unavailable, nuclear charges use the default fuse", this.what, error);
                return null;
            }
        }
    }
}
