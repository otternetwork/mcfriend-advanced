package net.donila.friend.mixin;

import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.task.OwnedMobs;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mobs from mcfriend:friendly (Guard Villagers guards, colony citizens) never take Borya as a target: a guard copies
 * the target of the hero player and answers Borya's stray arrows. Fabric only - it has no target event; Forge and
 * NeoForge cancel LivingChangeTargetEvent in their OwnedMobsTruce instead. Guard Villagers' own setTarget override
 * calls super, so this covers it.
 */
@Mixin(Mob.class)
public abstract class FriendlyMobTargetsBorya {
    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void mcfriend$notBorya(LivingEntity target, CallbackInfo info) {
        if (target instanceof BoryaEntity && OwnedMobs.friendly((Mob)(Object)this)) {
            info.cancel();
        }
    }
}
