package net.donila.friend.task;

import java.lang.reflect.Method;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Вопросы к API MineColonies через отражение, только чтение: чья земля
 * (IColonyManager.getInstance().getColonyByPosFromWorld(Level, BlockPos) -> IColony или null) и можно ли человеку на
 * ней и ломать, и ставить (IColony.getPermissions()). Игрок в игре - hasPermission(Player, Action): так колония
 * пропускает и оператора в творческом. Не в игре - getRank(UUID) и hasPermission(Rank, Action).
 */
final class ColonyRights {
    private static final String API = "com.minecolonies.api.colony.";
    private final Method instance;
    private final Method colonyAt;
    private final Method permissions;
    private final Method playerMay;
    private final Method rankOf;
    private final Method rankMay;
    private final Object breakBlocks;
    private final Object placeBlocks;

    /** rank - null, если такого класса нет: тогда по UUID не спросить ({@link #byUuid}). */
    ColonyRights(Class<?> manager, Class<?> colony, Class<?> rules, Class<?> action, Class<?> rank)
        throws ReflectiveOperationException {
        this.instance = manager.getMethod("getInstance");
        this.colonyAt = manager.getMethod("getColonyByPosFromWorld", Level.class, BlockPos.class);
        this.permissions = colony.getMethod("getPermissions");
        this.playerMay = rules.getMethod("hasPermission", Player.class, action);
        this.rankOf = rank == null ? null : method(rules, "getRank", UUID.class);
        this.rankMay = rank == null ? null : method(rules, "hasPermission", rank, action);
        this.breakBlocks = action.getField("BREAK_BLOCKS").get(null);
        this.placeBlocks = action.getField("PLACE_BLOCKS").get(null);
    }

    static ColonyRights find() throws ReflectiveOperationException {
        Class<?> rank = null;
        try {
            rank = Class.forName(API + "permissions.Rank");
        } catch (ClassNotFoundException missing) {
            // Скажет строка ниже.
        }
        ColonyRights found = new ColonyRights(Class.forName(API + "IColonyManager"), Class.forName(API + "IColony"),
            Class.forName(API + "permissions.IPermissions"), Class.forName(API + "permissions.Action"), rank);
        if (!found.byUuid()) {
            McFriend.LOGGER.warn("MineColonies has no ranks by UUID, the nearest player's rights count on colony land");
        }
        return found;
    }

    private static Method method(Class<?> owner, String name, Class<?>... arguments) {
        try {
            return owner.getMethod(name, arguments);
        } catch (NoSuchMethodException missing) {
            return null;
        }
    }

    /** Можно ли спросить о правах человека по UUID. Нельзя - считается, как раньше, ближайший игрок. */
    boolean byUuid() {
        return this.rankOf != null && this.rankMay != null;
    }

    Object colonyAt(Level level, BlockPos pos) throws ReflectiveOperationException {
        return this.colonyAt.invoke(this.instance.invoke(null), level, pos);
    }

    /** Можно ли тут человеку и ломать, и ставить. online - он же, если он в игре, иначе null. */
    boolean permits(Object colony, UUID person, Player online) throws ReflectiveOperationException {
        Object rules = this.permissions.invoke(colony);
        if (rules == null) {
            return false;
        }
        if (online != null) {
            return Boolean.TRUE.equals(this.playerMay.invoke(rules, online, this.breakBlocks))
                && Boolean.TRUE.equals(this.playerMay.invoke(rules, online, this.placeBlocks));
        }
        Object rank = person == null || !this.byUuid() ? null : this.rankOf.invoke(rules, person);
        return rank != null
            && Boolean.TRUE.equals(this.rankMay.invoke(rules, rank, this.breakBlocks))
            && Boolean.TRUE.equals(this.rankMay.invoke(rules, rank, this.placeBlocks));
    }
}
