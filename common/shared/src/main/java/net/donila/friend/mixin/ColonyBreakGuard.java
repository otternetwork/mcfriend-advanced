package net.donila.friend.mixin;

import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.task.Colonies;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Borya never breaks a block of mcfriend:never_break or one in a MineColonies colony that is closed to him. */
@Mixin(Level.class)
abstract class ColonyBreakGuard {
    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
        at = @At("HEAD"), cancellable = true)
    private void mcfriend$keepColonyBlock(BlockPos pos, boolean drops, Entity breaker, int depth,
                                          CallbackInfoReturnable<Boolean> callback) {
        if (!(breaker instanceof BoryaEntity borya)) return;
        Level world = (Level) (Object) this;
        if (Colonies.untouchable(borya, pos, world.getBlockState(pos))) {
            callback.setReturnValue(false);
        }
    }
}
