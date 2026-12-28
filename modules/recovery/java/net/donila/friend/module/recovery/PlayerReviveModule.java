package net.donila.friend.module.recovery;

import java.lang.reflect.Method;
import java.util.List;
import net.donila.friend.module.FriendModules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

final class PlayerReviveModule extends DownedPlayerModule {
    static final String ID = "playerrevive";
    static final String TITLE = "PlayerRevive";

    private Method getBleeding;
    private Method isBleeding;
    private Method helpers;
    private Method selfReviving;
    private Method revive;

    @Override public String id() { return ID; }

    @Override String title() { return TITLE; }

    @Override
    void bind() throws ReflectiveOperationException {
        Class<?> server = Class.forName("team.creative.playerrevive.server.PlayerReviveServer");
        getBleeding = server.getMethod("getBleeding", Player.class);
        revive = server.getMethod("revive", Player.class);
        Class<?> bleeding = getBleeding.getReturnType();
        isBleeding = bleeding.getMethod("isBleeding");
        helpers = bleeding.getMethod("revivingPlayers");
        try {
            selfReviving = bleeding.getMethod("isSelfReviving");
        } catch (NoSuchMethodException absentOnForge1201) {
            selfReviving = null;
        }
    }

    @Override
    boolean down(ServerPlayer player) throws ReflectiveOperationException {
        Object status = getBleeding.invoke(null, player);
        return status != null && (boolean) isBleeding.invoke(status);
    }

    @Override
    boolean helped(ServerPlayer player) throws ReflectiveOperationException {
        Object status = getBleeding.invoke(null, player);
        return !((List<?>) helpers.invoke(status)).isEmpty()
            || (selfReviving != null && (boolean) selfReviving.invoke(status));
    }

    @Override
    int duration() {
        return FriendModules.integer(ID + ".durationTicks", 20, 600);
    }

    @Override
    double reach() {
        return 3;
    }

    @Override
    void revive(ServerPlayer player) throws ReflectiveOperationException {
        revive.invoke(null, player);
    }
}
