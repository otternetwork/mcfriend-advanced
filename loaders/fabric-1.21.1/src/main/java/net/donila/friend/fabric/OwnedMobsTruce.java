package net.donila.friend.fabric;

import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.task.OwnedMobs;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.world.entity.Mob;

/**
 * Mobs from mcfriend:friendly (Guard Villagers guards) don't hurt Borya: a guard's stray arrow or a swing meant for a
 * monster next to him does no damage. Taking him as a target is stopped by the FriendlyMobTargetsBorya mixin. Unlike
 * Forge and NeoForge, Fabric keeps no truce with a player's pets: this covers mcfriend:friendly only.
 */
final class OwnedMobsTruce {
    private OwnedMobsTruce() {
    }

    static void register() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
            !(entity instanceof BoryaEntity && source.getEntity() instanceof Mob mob && OwnedMobs.friendly(mob)));
    }
}
