package net.donila.friend.forge;

import net.donila.friend.talk.Spectator;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * Forge events behind Borya's spectator lines ({@link Spectator}).
 *
 * <p>A block break is seen at the highest priority, before FallingTree (normal priority) takes the rest of the tree
 * down inside the same event, so the logs can still be counted. A magic teleport ({@code EntityTeleportEvent.EnderEntity})
 * is seen at the lowest priority and only when nobody cancelled it; on Forge 1.21.1 only vanilla endermen and
 * shulkers post it, Ars Nouveau has no Forge build there.
 */
final class SpectatorEvents {
    private SpectatorEvents() {
    }

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, BlockEvent.BreakEvent.class, event -> {
            if (event.getLevel() instanceof Level level) {
                Spectator.logBreaking(level, event.getPlayer(), event.getPos(), event.getState());
            }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, EntityTeleportEvent.EnderEntity.class,
            event -> Spectator.movedByMagic(event.getEntity()));
    }
}
