package net.donila.friend.forge;

import net.donila.friend.task.SleepGuard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * Borya's sleep guard ({@link SleepGuard}) learns that a player tried to lie down.
 *
 * <p>{@code PlayerSleepInBedEvent} is posted at the start of {@code ServerPlayer.startSleepInBed}, before the vanilla
 * checks, so the event alone does not say that monsters will block the sleep: {@link SleepGuard#triedToSleep} repeats
 * the vanilla checks. Seen at the lowest priority and only when no other mod has already refused the sleep.
 */
final class SleepGuardEvents {
    private SleepGuardEvents() {
    }

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayerSleepInBedEvent.class, event -> {
            if (event.getResultStatus() == null && event.getPos() != null && event.getEntity() instanceof ServerPlayer player) {
                SleepGuard.triedToSleep(player, event.getPos());
            }
        });
    }
}
