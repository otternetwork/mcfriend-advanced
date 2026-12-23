package net.donila.friend.mixin;

import java.util.List;
import net.donila.friend.task.HomeRepair;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Any explosion (creeper, TNT, crystal, bed, fireball): Borya remembers what it blew up in his home. */
@Mixin(Explosion.class)
abstract class ExplosionHomeRepair {
    @Shadow @Final private Level level;
    @Shadow @Final private double x;
    @Shadow @Final private double y;
    @Shadow @Final private double z;
    @Unique private List<HomeRepair.Blast> mcfriend$homes;

    @Inject(method = "finalizeExplosion", at = @At("HEAD"))
    private void mcfriend$beforeBlast(boolean particles, CallbackInfo ci) {
        Explosion self = (Explosion)(Object)this;
        mcfriend$homes = level instanceof ServerLevel world && self.interactsWithBlocks()
            ? HomeRepair.beforeBlast(world, new Vec3(x, y, z), self.getToBlow()) : null;
    }

    @Inject(method = "finalizeExplosion", at = @At("RETURN"))
    private void mcfriend$afterBlast(boolean particles, CallbackInfo ci) {
        if (mcfriend$homes != null && level instanceof ServerLevel world) HomeRepair.afterBlast(world, mcfriend$homes);
        mcfriend$homes = null;
    }
}
