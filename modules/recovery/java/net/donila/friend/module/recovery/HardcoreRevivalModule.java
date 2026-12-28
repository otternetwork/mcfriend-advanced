package net.donila.friend.module.recovery;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.donila.friend.module.FriendModules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Hardcore Revival (net.blay09.mods.hardcorerevival): a player at 0 HP is knocked out until another player holds
 * use on them for {@code rescueActionTicks}. That rescue is kept on the rescuer's own player data, so only a player
 * can do it; Borya wakes the player up through the mod's public {@code HardcoreRevivalAPI.wakeup} after the same time
 * and with the same rescue effects, or with {@code hardcorerevival.revive=false} only guards and calls for help.
 */
final class HardcoreRevivalModule extends DownedPlayerModule {
    static final String ID = "hardcorerevival";
    static final String TITLE = "Hardcore Revival";
    private static final String PACKAGE = "net.blay09.mods.hardcorerevival.";

    private Method isKnockedOut;
    private Method wakeup;
    private Method activeConfig;
    private Field rescueTicks;
    private Field rescueDistance;
    /** 1.21.1: {@code PlayerHardcoreRevivalManager.getRescueTarget(Player)}. */
    private Method rescueTarget;
    /** 1.20.1: {@code HardcoreRevival.getRevivalData(Entity).getRescueTargetId()}. */
    private Method revivalData;
    private Method rescueTargetId;

    @Override public String id() { return ID; }

    @Override String title() { return TITLE; }

    @Override
    void bind() throws ReflectiveOperationException {
        Class<?> api = Class.forName(PACKAGE + "api.HardcoreRevivalAPI");
        isKnockedOut = api.getMethod("isKnockedOut", Player.class);
        wakeup = api.getMethod("wakeup", Player.class, boolean.class);
        activeConfig = Class.forName(PACKAGE + "config.HardcoreRevivalConfig").getMethod("getActive");
        rescueTicks = activeConfig.getReturnType().getField("rescueActionTicks");
        rescueDistance = activeConfig.getReturnType().getField("rescueDistance");
        try {
            rescueTarget = Class.forName(PACKAGE + "PlayerHardcoreRevivalManager").getMethod("getRescueTarget", Player.class);
        } catch (ClassNotFoundException before1211) {
            revivalData = Class.forName(PACKAGE + "HardcoreRevival").getMethod("getRevivalData", Entity.class);
            rescueTargetId = revivalData.getReturnType().getMethod("getRescueTargetId");
        }
    }

    @Override
    boolean down(ServerPlayer player) throws ReflectiveOperationException {
        return (boolean) isKnockedOut.invoke(null, player);
    }

    @Override
    boolean helped(ServerPlayer player) throws ReflectiveOperationException {
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && rescues(other, player)) return true;
        }
        return false;
    }

    private boolean rescues(ServerPlayer rescuer, ServerPlayer player) throws ReflectiveOperationException {
        if (rescueTarget != null) {
            return rescueTarget.invoke(null, rescuer) instanceof Player target && target.getUUID().equals(player.getUUID());
        }
        return player.getUUID().equals(rescueTargetId.invoke(revivalData.invoke(null, rescuer)));
    }

    @Override
    int duration() throws ReflectiveOperationException {
        return rescueTicks.getInt(activeConfig.invoke(null));
    }

    @Override
    double reach() throws ReflectiveOperationException {
        return rescueDistance.getDouble(activeConfig.invoke(null));
    }

    @Override
    boolean revives() {
        return FriendModules.option(ID + ".revive", true);
    }

    @Override
    void revive(ServerPlayer player) throws ReflectiveOperationException {
        wakeup.invoke(null, player, true);
    }
}
