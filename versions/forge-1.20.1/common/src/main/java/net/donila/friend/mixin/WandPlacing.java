package net.donila.friend.mixin;

import net.donila.friend.home.Placed;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Building Wands places every block with {@code Level.setBlockAndUpdate}, past {@code BlockItem.place}, so
 * {@link BlockItemPlacing} never saw it: wand-built walls were not "placed by a player" and Borya could dig through
 * them. The same mark around the wand's {@code place_block(BlockPos, BlockState, Item, BlockAccounting)}.
 */
@Pseudo
@Mixin(targets = "net.nicguzzo.wands.wand.Wand", remap = false)
public abstract class WandPlacing {
    @Shadow(remap = false) public Player player;
    @Shadow(remap = false) public Level level;

    @Inject(method = "place_block", at = @At("HEAD"), remap = false)
    private void mcfriend$began(CallbackInfoReturnable<Boolean> cir) {
        if (this.player != null && this.level != null && !this.level.isClientSide()) {
            Placed.placesBegan();
        }
    }

    @Inject(method = "place_block", at = @At("RETURN"), remap = false)
    private void mcfriend$ended(CallbackInfoReturnable<Boolean> cir) {
        if (this.player != null && this.level != null && !this.level.isClientSide()) {
            Placed.placesEnded();
        }
    }
}
