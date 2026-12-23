package net.donila.friend.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Players that other mods create for their machines: Ars Nouveau turrets and Weald Walkers, deployers, mob crushers
 * (Forge {@code FakePlayer} and the like). They hit with a player's damage source, but nobody plays them.
 */
public final class FakePlayers {
    private FakePlayers() {
    }

    /** True for a server player that is not in the server's player list, so no client stands behind it. */
    public static boolean fake(Player player) {
        return player instanceof ServerPlayer serverPlayer
            && serverPlayer.server.getPlayerList().getPlayer(serverPlayer.getUUID()) != serverPlayer;
    }
}
