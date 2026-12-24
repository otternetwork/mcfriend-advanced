package net.donila.friend.mixin;

import net.donila.friend.module.recovery.RecoveryModule;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tombstone's DeathHandler places the grave block first and then calls setOwner(Player, long, boolean) on it. */
@Pseudo
@Mixin(targets = "ovh.corail.tombstone.block.entity.BlockEntityPlayerGrave", remap = false)
public abstract class RecoveryTombstonePlaced {
    @Inject(method = "setOwner(Lnet/minecraft/world/entity/player/Player;JZ)V", at = @At("RETURN"), remap = false,
        require = 0)
    private void mcfriend$rememberTombstone(CallbackInfo callback) {
        RecoveryModule.tombstonePlaced((BlockEntity) (Object) this);
    }
}
