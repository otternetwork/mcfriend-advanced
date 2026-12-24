package net.donila.friend.neoforge;

import com.mojang.authlib.GameProfile;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.vinery.VineryModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Picks ripe Vinery grapes with an empty hand through the block's own use, as a player would. */
final class VineryInteraction {
    static void register() {
        VineryModule.register(VineryInteraction::pick);
    }

    private static boolean pick(BoryaEntity borya, ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        if (!VineryModule.ripeGrapes(level.getBlockState(pos))) return false;
        FakePlayer actor = FakePlayerFactory.get(level, new GameProfile(borya.getUUID(), "[Borya]"));
        if (!level.mayInteract(actor, pos)) return false;
        actor.setPos(borya.getX(), borya.getY(), borya.getZ());
        actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Direction face = Direction.getNearest(borya.getX() - (pos.getX() + 0.5), borya.getEyeY() - (pos.getY() + 0.5),
            borya.getZ() - (pos.getZ() + 0.5));
        return actor.gameMode.useItemOn(actor, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false)).consumesAction();
    }
}
