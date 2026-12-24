package net.donila.friend.task;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.module.dynamictrees.DynamicTreesModule;
import net.donila.friend.wood.Trees;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class DynamicTreesAcceptance implements ModInitializer {
    private static final BlockPos TRUNK = new BlockPos(25, 100, 8);

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
            dispatcher.register(Commands.literal("mcfriend_test_dynamic_trees")
                .requires(source -> source.hasPermission(2))
                .executes(context -> {
                    try {
                        verifyFelling(context.getSource().getLevel());
                    } catch (RuntimeException e) {
                        context.getSource().sendFailure(Component.literal(String.valueOf(e.getMessage())));
                        throw e;
                    }
                    context.getSource().sendSuccess(() -> Component.literal("CI_FABRIC_DYNAMIC_TREES_OK"), false);
                    return 1;
                }))
        );
    }

    private static void verifyFelling(ServerLevel level) {
        var companions = level.getEntities(ModEntities.BORYA, entity -> entity.getTags().contains("ci_dynamic_trees"));
        require(companions.size() == 1, "expected one test companion");
        BoryaEntity borya = companions.get(0);
        borya.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));

        require(DynamicTreesModule.active(), "Dynamic Trees integration must be active");
        Trees.Tree tree = Trees.lookOver(level, TRUNK, null);
        require(tree != null && tree.lower().equals(TRUNK), "fixture must be a rooted Dynamic Trees trunk");
        BlockState branch = level.getBlockState(TRUNK);

        BlockPos first = Wood.whereStands(level, tree, borya, new LongOpenHashSet());
        require(first != null, "wood task must find an initial position");
        moveTo(borya, first);
        require(DynamicTreesModule.canStartFelling(borya, level, TRUNK), "initial position must allow felling");

        BlockPos close = closeStand(first);
        int growth = (int) Math.ceil(borya.getBbHeight());
        // У этой ёлки над соседней клеткой висят листья, поэтому ближняя стойка
        // бывает занята. Проверяем близкий удар только там, где Боря реально встаёт.
        if (!close.equals(first) && Wood.mayStands(level, close, growth)) {
            moveTo(borya, close);
            require(DynamicTreesModule.canStartFelling(borya, level, TRUNK),
                "close stand must allow felling even when the sight ray hits the top of the trunk");
            moveTo(borya, first);
        }

        Direction side = standingSide(first, TRUNK);
        level.setBlockAndUpdate(first.relative(side.getClockWise()), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(first.relative(side.getCounterClockWise()), Blocks.STONE.defaultBlockState());
        require(!DynamicTreesModule.canStartFelling(borya, level, TRUNK), "blocked sideways escape must prevent the first swing");

        BlockPos alternate = Wood.whereStands(level, tree, borya, new LongOpenHashSet());
        require(alternate != null && !alternate.equals(first), "wood task must choose another position for the same tree");
        moveTo(borya, alternate);
        require(DynamicTreesModule.canStartFelling(borya, level, TRUNK), "alternate position must allow felling with both barriers still in place");
        require(DynamicTreesModule.fell(borya, level, TRUNK, branch), "felling must finish from the alternate position");
        require(!DynamicTreesModule.branch(level.getBlockState(TRUNK)), "lower trunk must be gone after felling");
    }

    private static void moveTo(BoryaEntity borya, BlockPos feet) {
        Vec3 position = Vec3.atBottomCenterOf(feet);
        borya.setPos(position.x, position.y, position.z);
    }

    private static BlockPos closeStand(BlockPos first) {
        int dx = Integer.signum(first.getX() - TRUNK.getX());
        int dz = Integer.signum(first.getZ() - TRUNK.getZ());
        if (dx == 0 && dz == 0) {
            return first;
        }
        if (Math.abs(first.getX() - TRUNK.getX()) >= Math.abs(first.getZ() - TRUNK.getZ())) {
            return new BlockPos(TRUNK.getX() + dx, first.getY(), TRUNK.getZ());
        }
        return new BlockPos(TRUNK.getX(), first.getY(), TRUNK.getZ() + dz);
    }

    private static Direction standingSide(BlockPos feet, BlockPos cut) {
        int dx = feet.getX() - cut.getX();
        int dz = feet.getZ() - cut.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private static void require(boolean passed, String message) {
        if (!passed) {
            throw new IllegalStateException(message);
        }
    }
}
