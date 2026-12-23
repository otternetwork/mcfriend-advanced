package net.donila.friend.mixin;

import net.donila.friend.skills.BoryaProgress;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.command.TimeCommand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** /time add явно проматывает время: Боря его прожил, в отличие от перевода часов /time set. */
@Mixin(TimeCommand.class)
public abstract class TimeAddLived {
    @Inject(method = "executeAdd(Lnet/minecraft/server/command/ServerCommandSource;I)I", at = @At("HEAD"))
    private static void mcfriendTimeAdded(ServerCommandSource source, int time, CallbackInfoReturnable<Integer> cir) {
        BoryaProgress.timeAdded(time);
    }
}
