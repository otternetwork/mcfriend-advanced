package net.donila.friend.forge;

import java.util.List;
import net.donila.friend.task.Rescue;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * A player's death drops, for Borya to gather and give back ({@link Rescue}). Listened to last and only when no grave
 * or corpse mod cancelled the event; whatever a later listener still removes is filtered out next tick, because only
 * the item entities that really lie in the world are kept. With keepInventory the list is empty.
 */
final class PlayerDropsRescue {
    private PlayerDropsRescue() {
    }

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDropsEvent.class, PlayerDropsRescue::dropped);
    }

    private static void dropped(LivingDropsEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !event.getDrops().isEmpty()) {
            Rescue.dropped(player, List.copyOf(event.getDrops()));
        }
    }
}
