package net.donila.friend.module.boats;

import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.platform.Platform;
import net.donila.friend.task.OtherWorld;
import net.donila.friend.task.Teleport;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Vanilla saves a vehicle that carries one player into that player's data when he leaves, with every passenger
 * (PlayerList.remove, also for each player when the server stops), and removes it from the world. Borya is one per
 * world, so he must never go with it: the platform's logout event fires before that save (Forge/NeoForge
 * firePlayerLoggedOut at the top of PlayerList.remove, Fabric DISCONNECT before onDisconnected), and here he gets
 * off whatever the vehicle is (a boat, an aircraft) and wherever it is: next to it, else on the ground under it or
 * around, else at home.
 */
public final class SeatOnLogout {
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
     * Off a vehicle in the air or on open water: onto the ground under that point or around it, else home, else the
     * world spawn (the same Teleport.inWorld places he is moved to from another world).
     */
    static void toSafeGround(BoryaEntity borya, BlockPos from, String why) {
        Level level = borya.level();
        BlockPos ground = groundBelow(level, from);
        if (ground != null && Teleport.inWorld(borya, ground, why + " - на землю под транспортом")) return;
        if (OtherWorld.top(level)) {
            HomeMemory.Home home = borya.home().home();
            if (home != null && Teleport.inWorld(borya, BlockPos.containing(home.x(), home.lower(), home.z()),
                    why + " - под ним встать негде, домой")) return;
            if (Teleport.inWorld(borya, level.getSharedSpawnPos(), why + " - к точке появления мира")) return;
        }
        McFriend.LOGGER.warn("Боря: {} - встать негде, сошёл с транспорта в {}", why, borya.blockPosition().toShortString());
    }

    /** The cell above the first solid block or liquid straight under the vehicle, or null over the void. */
    private static BlockPos groundBelow(Level level, BlockPos from) {
        for (BlockPos.MutableBlockPos cell = from.mutable(); cell.getY() >= level.getMinBuildHeight(); cell.move(0, -1, 0)) {
            if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty() || !level.getFluidState(cell).isEmpty()) {
                return cell.above();
            }
        }
        return null;
    }
}
