package net.donila.friend.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.donila.friend.module.FriendModules;
import net.donila.friend.module.carryon.CarryOnModule;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

@Pseudo
@Mixin(targets = "tschipp.carryon.common.carry.PickupHandler", remap = false)
public abstract class CarryOnPickup {
    @Inject(method = "tryPickupEntity", at = @At("HEAD"), cancellable = true, remap = false)
    private static void mcfriend$owner(ServerPlayer player, Entity target, java.util.function.Function<Entity, Boolean> callback, CallbackInfoReturnable<Boolean> result) {
        CarryOnModule.endLift();
        if (!(target instanceof BoryaEntity)) {
            return;
        }

        if (!FriendModules.canPickUp((BoryaEntity) target, player.getUUID())) {
            result.setReturnValue(false);
        } else if (FriendModules.enabled("carryon")) {
            CarryOnModule.beginLift((ServerLevel) player.level());
        }
    }

    @Inject(method = "tryPickupEntity", at = @At("RETURN"), remap = false)
    private static void mcfriend$lifted(ServerPlayer player, Entity target, java.util.function.Function<Entity, Boolean> callback, CallbackInfoReturnable<Boolean> result) {
        CarryOnModule.endLift();
    }
}
