package net.donila.friend.fabric;

import net.donila.friend.talk.Spectator;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;

/**
 * Fabric events behind Borya's spectator lines ({@link Spectator}).
 *
 * <p>Fabric has no listener priorities, so the order against FallingTree in {@code PlayerBlockBreakEvents.BEFORE}
 * is not ours to choose. It does not matter for counting: FallingTree on Fabric fells the tree in
 * {@code AFTER}, so in {@code BEFORE} the tree is still standing. If FallingTree runs first and cancels the break
 * (its {@code shouldCancelEvent}), Fabric stops there and Borya sees nothing - nothing was felled then either.
 * There is no ender-teleport event on Fabric (and no Ars Nouveau), so the spell line stays silent here.
 */
final class SpectatorEvents {
    private SpectatorEvents() {
    }

    static void register() {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            Spectator.logBreaking(level, player, pos, state);
            return true;
        });
    }
}
