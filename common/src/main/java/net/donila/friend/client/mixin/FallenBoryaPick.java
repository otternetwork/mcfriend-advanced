package net.donila.friend.client.mixin;

import net.donila.friend.client.FallenPick;
import net.donila.friend.platform.ClientOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Между выбором цели и обработкой кнопок в том же тике событий у загрузчиков нет, поэтому миксин. */
@ClientOnly
@Mixin(GameRenderer.class)
public abstract class FallenBoryaPick {
    @Shadow
    @Final
    Minecraft minecraft;

    @Inject(method = "pick(F)V", at = @At("TAIL"))
    private void mcfriend$aimAtFallenBorya(float partialTick, CallbackInfo ci) {
        double reach = minecraft.player == null ? 0.0 : minecraft.player.entityInteractionRange();
        FallenPick.afterPick(minecraft, partialTick, reach);
    }
}
