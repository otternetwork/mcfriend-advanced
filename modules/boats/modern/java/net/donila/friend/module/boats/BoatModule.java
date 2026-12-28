package net.donila.friend.module.boats;

import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class BoatModule implements FriendModule {
    private static final String PILOT = "mcfriend.boat.pilot:";
    // From the boat's middle to his: clear of the hull (1.375 wide) at any angle.
    private static final double BESIDE = 1.5;

    public static void registerSettings() {
        FriendModules.define("boats.boardDistance", "3");
        FriendModules.define("boats.leaveDistance", "6");
    }

    @Override
    public String id() {
        return "boats";
    }

    @Override
    public void tick(BoryaEntity borya) {
        String tag = pilotTag(borya);
        if (tag != null) {
            if (borya.getVehicle() instanceof Boat boat) {
                tryLeave(borya, boat, tag);
                return;
            }
            borya.removeTag(tag);
        }

        // Seated without this module: a boat boards a mob that bumps into it (Boat.push). With a player aboard he is
        // that player's passenger as if boarded below; in a boat nobody steers he gets off instead of sitting there
        // until someone breaks it (BoryaEntity.canRide keeps him out of empty boats from now on).
        if (borya.getVehicle() instanceof Boat boat) {
            Player pilot = boat.getPassengers().stream().filter(Player.class::isInstance).map(Player.class::cast)
                .findFirst().orElse(null);
            if (pilot != null) {
                borya.addTag(PILOT + pilot.getUUID());
            } else {
                borya.stopRiding();
                McFriend.LOGGER.info("Боря: сидел в лодке без игрока - вышел, {}", borya.blockPosition().toShortString());
            }
            return;
        }

        if (borya.isPassenger() || borya.inFaint() || borya.isSleeping() || borya.getTarget() != null) return;
        Player player = borya.tasks().boatCompanion();
        if (player == null || player.level() != borya.level() || !(player.getVehicle() instanceof Boat boat)
                || boat instanceof ChestBoat || boat.getVariant() == Boat.Type.BAMBOO
                || boat.getPassengers().size() != 1 || boat.getPassengers().get(0) != player
                || borya.distanceTo(player) > FriendModules.integer("boats.boardDistance", 1, 5)
                || !borya.hasLineOfSight(player)) return;
        if (borya.startRiding(boat)) {
            borya.addTag(PILOT + player.getUUID());
            borya.stop();
        }
    }

    public static boolean passenger(BoryaEntity borya) {
        return borya.getVehicle() instanceof Boat && pilotTag(borya) != null;
    }

    private static String pilotTag(BoryaEntity borya) {
        for (String tag : borya.getTags()) {
            if (tag.startsWith(PILOT)) {
                try {
                    UUID.fromString(tag.substring(PILOT.length()));
                    return tag;
                } catch (IllegalArgumentException ignored) {
                    // Ignore a malformed tag from edited entity data.
                }
            }
        }
        return null;
    }

    private static void tryLeave(BoryaEntity borya, Boat boat, String tag) {
        Level level = borya.level();
        UUID pilot = UUID.fromString(tag.substring(PILOT.length()));
        Player player = level.getPlayerByUUID(pilot);
        // Keep the seat during a disconnect or a brief exit beside the boat. Online but not in this world: you went
        // through a portal without him, and he does not wait for you in the boat.
        if (player == null ? !online(level, pilot) : player.getVehicle() == boat
                || player.distanceTo(boat) <= FriendModules.integer("boats.leaveDistance", 3, 32)) return;

        BlockPos origin = boat.blockPosition();
        BlockPos landing = null;
        double nearest = 25.0;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-4, -1, -4), origin.offset(4, 2, 4))) {
            double distance = pos.distSqr(origin);
            if (distance >= nearest || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) continue;
            BlockPos floor = pos.below();
            BlockState ground = level.getBlockState(floor);
            if (!level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())
                    || !ground.getFluidState().isEmpty() || ground.is(Blocks.MAGMA_BLOCK)
                    || !ground.isFaceSturdy(level, floor, Direction.UP)) continue;
            double x = pos.getX() + 0.5;
            double y = pos.getY();
            double z = pos.getZ() + 0.5;
            if (!level.noCollision(borya, borya.getBoundingBox().move(x - borya.getX(), y - borya.getY(), z - borya.getZ()))) continue;
            Vec3 landingHead = new Vec3(x, y + borya.getEyeHeight(), z);
            if (level.clip(new ClipContext(borya.getEyePosition(), landingHead,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, borya)).getType() != HitResult.Type.MISS) continue;
            landing = pos.immutable();
            nearest = distance;
        }
        if (landing != null) {
            borya.stopRiding();
            borya.setPos(landing.getX() + 0.5, landing.getY(), landing.getZ() + 0.5);
            borya.removeTag(tag);
        } else if ((boat.isInWater() || boat.onGround())
                && boat.getPassengers().stream().noneMatch(Player.class::isInstance)) {
            // No shore in reach, the same rule as AircraftModule.seated. You are in this world: into the water beside
            // the boat, he swims after you on his own. You are in another one: dry land or home, never water.
            borya.stopRiding();
            borya.removeTag(tag);
            if (player == null) {
                SeatOnLogout.toSafeGround(borya, origin, "игрок в другом мире, а он в лодке");
            } else {
                intoWater(borya, boat, player);
                McFriend.LOGGER.info("Боря: игрок ушёл от лодки, берега рядом нет - вылез к нему, {}",
                    borya.blockPosition().toShortString());
            }
        }
    }

    /** The player is on the server, whatever world they are in. */
    private static boolean online(Level level, UUID player) {
        return level.getServer() != null && level.getServer().getPlayerList().getPlayer(player) != null;
    }

    /** Off the boat's top, where vanilla leaves a passenger on open water: beside the hull, on the player's side. */
    private static void intoWater(BoryaEntity borya, Boat boat, Player player) {
        Vec3 toPlayer = new Vec3(player.getX() - boat.getX(), 0.0, player.getZ() - boat.getZ()).normalize();
        // Straight up or down from the boat there is no side to choose: he stays where vanilla put him.
        if (toPlayer.lengthSqr() == 0.0) return;
        Vec3 beside = boat.position().add(toPlayer.scale(BESIDE));
        if (!borya.level().getFluidState(BlockPos.containing(beside)).is(FluidTags.WATER)
                || !borya.level().noCollision(borya, borya.getBoundingBox().move(beside.subtract(borya.position())))) return;
        borya.setPos(beside.x, beside.y, beside.z);
    }
}
