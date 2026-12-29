package net.donila.friend.module.boats;

import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.platform.Platform;
import net.donila.friend.move.Heat;
import net.donila.friend.move.Terrain;
import net.donila.friend.task.OtherWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Vanilla saves a vehicle that carries one player into that player's data when he leaves, with every passenger
 * (PlayerList.remove, also for each player when the server stops), and removes it from the world. Borya is one per
 * world, so he must never go with it: the platform's logout event fires before that save (Forge/NeoForge
 * firePlayerLoggedOut at the top of PlayerList.remove, Fabric DISCONNECT before onDisconnected), and here he gets
 * off whatever the vehicle is (a boat, an aircraft) and wherever it is: next to it, else on the ground under it or
 * around (dry land only), else at home.
 */
public final class SeatOnLogout {
    // Dry land is looked for this many blocks around (the shore of a lake) and this many up or down.
    private static final int DRY_REACH = 32;
    private static final int DRY_SPAN = 8;
    private static boolean listening;

    private SeatOnLogout() {
    }

    public static void register() {
        if (listening) return;
        listening = true;
        Platform.get().events().playerDisconnect((player, server) -> leaves(player));
    }

    private static void leaves(ServerPlayer player) {
        Entity vehicle = player.getRootVehicle();
        if (vehicle == player) return;
        List<BoryaEntity> aboard = vehicle.getPassengersAndSelf()
                .filter(BoryaEntity.class::isInstance).map(BoryaEntity.class::cast).toList();
        for (BoryaEntity borya : aboard) getsOff(borya, vehicle);
    }

    private static void getsOff(BoryaEntity borya, Entity vehicle) {
        BlockPos landing = AircraftModule.landing(borya, vehicle);
        borya.stopRiding();
        AircraftModule.forget(borya);
        if (landing != null) {
            borya.setPos(landing.getX() + 0.5, landing.getY(), landing.getZ() + 0.5);
            McFriend.LOGGER.info("Боря: игрок вышел из игры - встал рядом с транспортом, {}", landing.toShortString());
            return;
        }
        toSafeGround(borya, vehicle.blockPosition(), "игрок вышел из игры в пути");
    }

    /**
     * Off a vehicle in the air or on open water: onto dry land under that point or around it (the shore), else at
     * home, else at the world spawn. Never into water: every cell is checked by {@link #dry}, not by Teleport.inWorld,
     * whose first, close search does not look at fluids.
     */
    static void toSafeGround(BoryaEntity borya, BlockPos from, String why) {
        Level level = borya.level();
        BlockPos ground = groundBelow(level, from);
        if (ground != null && toDry(borya, ground, why + " - на сушу под транспортом или у берега")) return;
        if (OtherWorld.top(level)) {
            HomeMemory.Home home = borya.home().home();
            if (home != null && toDry(borya, BlockPos.containing(home.x(), home.lower(), home.z()),
                    why + " - рядом суши нет, домой")) return;
            if (toDry(borya, level.getSharedSpawnPos(), why + " - к точке появления мира")) return;
        }
        McFriend.LOGGER.warn("Боря: {} - сухого места нет, сошёл с транспорта в {}", why, borya.blockPosition().toShortString());
    }

    /** The nearest dry cell around near (rings out to DRY_REACH, heights within DRY_SPAN of near): moves him there. */
    private static boolean toDry(BoryaEntity borya, BlockPos near, String why) {
        Level level = borya.level();
        Heat heat = Heat.of(level);
        double height = borya.getBbHeight();
        for (int ring = 0; ring <= DRY_REACH; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    BlockPos column = near.offset(dx, 0, dz);
                    if (!level.getWorldBorder().isWithinBounds(column)) continue;
                    level.getChunk(column);
                    BlockPos feet = dryIn(level, column, height, heat);
                    if (feet == null) continue;
                    borya.stop();
                    borya.teleportTo(feet.getX() + 0.5, Terrain.footHeight(level, feet), feet.getZ() + 0.5);
                    borya.setDeltaMovement(Vec3.ZERO);
                    borya.resetFallDistance();
                    McFriend.LOGGER.info("Боря: {}, {}", why, feet.toShortString());
                    return true;
                }
            }
        }
        return false;
    }

    /** The dry cell in this column closest in height to the column's Y (lower first), or null. */
    private static BlockPos dryIn(Level level, BlockPos column, double height, Heat heat) {
        for (int dy = 0; dy <= DRY_SPAN; dy++) {
            BlockPos lower = column.below(dy);
            if (dry(level, lower, height, heat)) return lower;
            BlockPos upper = column.above(dy);
            if (dy > 0 && dry(level, upper, height, heat)) return upper;
        }
        return null;
    }

    /** Standable, no fluid at the feet, up to the head or in the block below, nothing that hurts or holds him. */
    private static boolean dry(Level level, BlockPos feet, double height, Heat heat) {
        if (feet.getY() <= level.getMinBuildHeight() || feet.getY() + height >= level.getMaxBuildHeight()) return false;
        if (!level.getFluidState(feet.below()).isEmpty()) return false;
        int cells = Mth.ceil(height);
        for (int up = 0; up < cells; up++) {
            if (!level.getFluidState(feet.above(up)).isEmpty()) return false;
        }
        return Terrain.standable(level, feet, height)
                && !Terrain.painStands(level, feet)
                && !Terrain.byThorns(level, feet)
                && !level.getBlockState(feet).is(Blocks.COBWEB)
                && heat.body(feet) >= 3;
    }

    /** The cell above the first solid block or liquid straight under the vehicle (a reference height), or null. */
    private static BlockPos groundBelow(Level level, BlockPos from) {
        for (BlockPos.MutableBlockPos cell = from.mutable(); cell.getY() >= level.getMinBuildHeight(); cell.move(0, -1, 0)) {
            if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty() || !level.getFluidState(cell).isEmpty()) {
                return cell.above();
            }
        }
        return null;
    }
}
