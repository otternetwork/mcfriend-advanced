package net.donila.friend.mixin;

import net.donila.friend.skills.BoryaProgress;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.TimeCommand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** /time add явно проматывает время: Боря его прожил, в отличие от перевода часов /time set. */
@Mixin(TimeCommand.class)
public abstract class TimeAddLived {
    @Inject(method = "addTime", at = @At("HEAD"))
    private static void mcfriend$timeAdded(CommandSourceStack source, int time, CallbackInfoReturnable<Integer> cir) {
        BoryaProgress.timeAdded(time);
    }
}
