package net.donila.friend.neoforge;

import net.donila.friend.talk.Spectator;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * NeoForge events behind Borya's spectator lines ({@link Spectator}).
 *
 * <p>A block break is seen at the highest priority, before FallingTree (normal priority) takes the rest of the tree
 * down inside the same event, so the logs can still be counted. A magic teleport ({@code EntityTeleportEvent.EnderEntity},
 * which Ars Nouveau's Blink posts for every entity it warps) is seen at the lowest priority and only when nobody
 * cancelled it.
 */
final class SpectatorEvents {
    private SpectatorEvents() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, BlockEvent.BreakEvent.class, event -> {
            if (event.getLevel() instanceof Level level) {
                Spectator.logBreaking(level, event.getPlayer(), event.getPos(), event.getState());
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, EntityTeleportEvent.EnderEntity.class,
            event -> Spectator.movedByMagic(event.getEntity()));
    }
}
