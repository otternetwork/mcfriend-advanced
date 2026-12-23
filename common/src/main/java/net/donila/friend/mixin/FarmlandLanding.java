package net.donila.friend.mixin;

import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.task.GardenRepair;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Боря не затаптывает пашню, когда приземляется после прыжка или в бою. Отменяется только превращение в
 * землю: урон от падения, другие существа и высыхание пашни остаются как в ванили. Грядку, затоптанную кем-то
 * другим, запоминает {@link GardenRepair}, чтобы Боря её потом вскопал и засадил тем же.
 */
@Mixin(FarmBlock.class)
public abstract class FarmlandLanding {
    @Redirect(
        method = "fallOn",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/FarmBlock;turnToDirt(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V")
    )
    private void mcfriend$notByBorya(Entity entity, BlockState state, Level level, BlockPos pos) {
        if (entity instanceof BoryaEntity) {
            return;
        }
        GardenRepair.trampled(level, pos);
        FarmBlock.turnToDirt(entity, state, level, pos);
    }
}
