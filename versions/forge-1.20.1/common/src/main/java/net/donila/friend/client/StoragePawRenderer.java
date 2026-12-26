package net.donila.friend.client;

import net.donila.friend.platform.Client;
import net.donila.friend.platform.ClientOnly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.donila.friend.McFriend;
import net.donila.friend.home.StoragePaws;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

// Лапка на лицевой стороне Бориного хранилища (StorageMarks): та же картинка, что на его кровати
// (BedPawRenderer), маленькая, в нижнем углу - на неподвижной части, не на крышке. Лицо - по свойству FACING блока,
// глубина - по его форме (сундук уже блока, бочка и ящики во весь блок). У двойного сундука - одна, на левой половине.
// По мотивам MrGlany/myfriend-Borya-reborn client/StockPawRenderer.
@ClientOnly
public final class StoragePawRenderer {
    private static final ResourceLocation PAW = McFriend.id("textures/block/borya_paw.png");
    private static final double SAW = 48.0;
    private static final double WIDTH = 0.24;
    private static final double HEIGHT = 0.21;
    private static final double ASIDE = 0.24;
    private static final double LOWER = 0.18;
    private static final double OFF_FACE = 0.002;
    private static StoragePaws marks;

    private StoragePawRenderer() {
    }

    public static void accept(StoragePaws packet) {
        marks = packet;
    }

    public static void forget() {
        marks = null;
    }

    public static void render(Client.WorldRender context) {
        StoragePaws shown = marks;
        if (shown == null || shown.marks().length == 0) {
            return;
        }

        ClientLevel world3 = context.world();
        MultiBufferSource buffers = context.consumers();
        if (world3 == null || buffers == null || !world3.dimension().location().equals(shown.dimension())) {
            return;
        }

        Vec3 camera = context.camera().getPosition();
        PoseStack stack = context.matrixStack();
        VertexConsumer brush = null;
        for (long packed : shown.marks()) {
            BlockPos where = BlockPos.of(packed);
            if (where.distToCenterSqr(camera) > SAW * SAW) {
                continue;
            }

            BlockState state = world3.getBlockState(where);
            Direction face = face(state);
            if (face == null || state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) == ChestType.RIGHT) {
                continue;
            }

            if (brush == null) {
                brush = buffers.getBuffer(RenderType.entityCutoutNoCull(PAW));
            }

            Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
            // Вправо и вниз - как видит тот, кто смотрит на это лицо.
            Vec3 right = face.getAxis().isVertical() ? new Vec3(1.0, 0.0, 0.0) : new Vec3(normal.z, 0.0, -normal.x);
            Vec3 down = face.getAxis().isVertical() ? new Vec3(0.0, 0.0, face == Direction.UP ? 1.0 : -1.0) : new Vec3(0.0, -1.0, 0.0);
            Vec3 center = new Vec3(0.5, 0.5, 0.5)
                .add(normal.scale(depth(world3, where, state, face) + OFF_FACE))
                .add(right.scale(ASIDE))
                .add(down.scale(face.getAxis().isVertical() ? 0.0 : LOWER));
            int lightN = LevelRenderer.getLightColor(world3, where.relative(face));
            stack.pushPose();
            stack.translate(where.getX() - camera.x, where.getY() - camera.y, where.getZ() - camera.z);
            Pose pose = stack.last();
            float[][] texture2 = new float[][]{{0.0F, 0.0F}, {1.0F, 0.0F}, {1.0F, 1.0F}, {0.0F, 1.0F}};
            for (float[] by : texture2) {
                Vec3 corner = center.add(right.scale((by[0] - 0.5) * WIDTH)).add(down.scale((by[1] - 0.5) * HEIGHT));
                brush.vertex(pose.pose(), (float)corner.x, (float)corner.y, (float)corner.z)
                    .color(255, 255, 255, 255)
                    .uv(by[0] * BedPawRenderer.PAW_U, by[1] * BedPawRenderer.PAW_V)
                    .overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(lightN)
                    .normal(pose.normal(), (float)normal.x, (float)normal.y, (float)normal.z)
                    .endVertex();
            }

            stack.popPose();
        }
    }

    // Куда смотрит хранилище: сундук, железный сундук, ящик - FACING по горизонтали, бочка - FACING в любую сторону.
    // Без такого свойства лапку не рисуем: не знаем, где лицо.
    private static Direction face(BlockState state) {
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        } else if (state.hasProperty(BlockStateProperties.FACING)) {
            return state.getValue(BlockStateProperties.FACING);
        } else {
            return null;
        }
    }

    // Насколько лицо отстоит от середины блока.
    private static double depth(ClientLevel world3, BlockPos where, BlockState state, Direction face) {
        VoxelShape shape = state.getShape(world3, where);
        if (shape.isEmpty()) {
            return 0.5;
        }

        return face.getAxisDirection() == Direction.AxisDirection.POSITIVE
            ? shape.max(face.getAxis()) - 0.5
            : 0.5 - shape.min(face.getAxis());
    }
}
