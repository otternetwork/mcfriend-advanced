package net.donila.friend.mixin;

import net.donila.friend.module.carryon.CarryOnModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Carry On forbids everything in {@code c:capturing_not_supported}, and Borya is there because of mob catchers. Being
 * carried by hand is our own feature, so the list does not apply to him. The method exists for blocks and for entities;
 * who is being lifted comes from {@link CarryOnPickup}, so no descriptor is needed, which would differ on Fabric.
 */
@Pseudo
@Mixin(targets = "tschipp.carryon.common.config.ListHandler", remap = false)
public abstract class CarryOnPermits {
    @Inject(method = "isPermitted*", at = @At("HEAD"), cancellable = true, remap = false)
    private static void mcfriend$borya(CallbackInfoReturnable<Boolean> result) {
        if (CarryOnModule.liftingBorya()) {
            result.setReturnValue(true);
        }
    }
}
