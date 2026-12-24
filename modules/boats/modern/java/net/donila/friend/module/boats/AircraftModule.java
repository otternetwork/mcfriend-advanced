package net.donila.friend.module.boats;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Optional Immersive Aircraft (mod id "immersive_aircraft") integration. When the player Borya follows sits in an
 * aircraft with a free seat, he boards as a passenger, like {@link BoatModule} does with boats. He never boards an
 * empty or armed aircraft (a mob in the last seat would take the gunner's place) and never takes the last free seat
 * from a player standing by. He leaves only when the aircraft rests on the ground or water, onto a standable cell,
 * never in the air. When the pilot bails out, the engine and the controls are cut, as the mod does for an empty
 * aircraft, so it comes down and Borya waits seated until it settles. A logout or a server stop with him aboard is
 * {@link SeatOnLogout}'s job. Upstream is reached only through reflection;
 * a mismatch logs once and turns the module off.
 */
public final class AircraftModule implements FriendModule {
    private static final String ID = "immersiveAircraft";
    private static final String MOD = "immersive_aircraft";
    private static final String UPSTREAM = "immersive_aircraft.entity.";
    private static final String WITH = "mcfriend.aircraft.with:";
    // The hull moved less than this per tick (blocks) for STILL_TICKS in a row: it has stopped.
    private static final double STILL_STEP = 0.05;
    private static final int STILL_TICKS = 20;
    private static final int LANDING_REACH = 6;
    private static AircraftModule active;

    private final WeakHashMap<BoryaEntity, Hull> hulls = new WeakHashMap<>();
    private Class<?> vehicleClass;
    private Class<?> armedClass;
    private Class<?> engineClass;
    private Method passengerSpace;
    private Method weapons;
    private Method setInputs;
    private Method setEngineTarget;

    public static void register() {
        active = null;
        FriendModules.define(ID + ".boardDistance", "4");
        FriendModules.define(ID + ".leaveDistance", "6");
        FriendModules.register(ID, MOD, AircraftModule::new);
    }

    private static final class Hull {
        Vec3 last;
        int still;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void serverStarted() {
        active = null;
        hulls.clear();
        try {
            vehicleClass = Class.forName(UPSTREAM + "VehicleEntity");
            armedClass = Class.forName(UPSTREAM + "InventoryVehicleEntity");
            engineClass = Class.forName(UPSTREAM + "EngineVehicle");
            passengerSpace = vehicleClass.getMethod("getPassengerSpace");
            setInputs = vehicleClass.getMethod("setInputs", float.class, float.class, float.class);
            weapons = armedClass.getMethod("getWeapons");
            setEngineTarget = engineClass.getMethod("setEngineTarget", float.class);
            active = this;
        } catch (ReflectiveOperationException | LinkageError error) {
            unavailable(error);
        }
    }

    private static void unavailable(Throwable error) {
        active = null;
        McFriend.LOGGER.warn("Immersive Aircraft integration disabled: {}", error.toString());
    }

    @Override
    public boolean ridesWithPlayer(BoryaEntity borya) {
        return active == this && withTag(borya) != null && vehicleClass.isInstance(borya.getVehicle());
    }

    @Override
    public void tick(BoryaEntity borya) {
        if (active != this) return;
        try {
            Entity vehicle = borya.getVehicle();
            if (vehicleClass.isInstance(vehicle)) {
                seated(borya, vehicle);
                return;
            }
            hulls.remove(borya);
            String tag = withTag(borya);
            if (tag != null) {
                borya.removeTag(tag);
                // 1.21.1 takes riders through a portal with the vehicle; he may not change worlds, so he is left at
                // the portal, maybe high up or over water, while you are gone: onto dry land. (A wrecked aircraft
                // leaves you here: he falls as you do.)
                Player player = borya.level().getPlayerByUUID(UUID.fromString(tag.substring(WITH.length())));
                if (player == null && (!borya.onGround() || borya.isInWater())) {
                    SeatOnLogout.toSafeGround(borya, borya.blockPosition(), "аппарат ушёл в портал без него");
                }
            }
            if (vehicle == null) board(borya);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            unavailable(error);
        }
    }

    private void board(BoryaEntity borya) throws ReflectiveOperationException {
        if (borya.inFaint() || borya.isSleeping() || borya.getTarget() != null) return;
        Player player = borya.tasks().boatCompanion();
        if (player == null || player.level() != borya.level()) return;
        Entity aircraft = player.getVehicle();
        if (!vehicleClass.isInstance(aircraft) || !nearGround(aircraft) || armed(aircraft)
                || !aboardPlayer(aircraft)
                || borya.distanceTo(player) > FriendModules.integer(ID + ".boardDistance", 1, 8)
                || !borya.hasLineOfSight(player)) return;
        // Every player standing by may still want a seat: take one only if a seat stays free for each of them.
        if (freeSeats(aircraft) <= onFootNearby(aircraft)) return;
        if (borya.startRiding(aircraft)) {
            borya.addTag(WITH + player.getUUID());
            borya.stop();
        }
    }

    private void seated(BoryaEntity borya, Entity aircraft) throws ReflectiveOperationException {
        Hull hull = hulls.computeIfAbsent(borya, key -> new Hull());
        Vec3 here = aircraft.position();
        hull.still = hull.last != null && here.distanceTo(hull.last) < STILL_STEP ? hull.still + 1 : 0;
        hull.last = here;

        boolean playerAboard = aboardPlayer(aircraft);
        if (!playerAboard) {
            // The pilot bailed out or it was never his flight: what the mod does for an empty aircraft.
            setInputs.invoke(aircraft, 0.0F, 0.0F, 0.0F);
            if (engineClass.isInstance(aircraft)) setEngineTarget.invoke(aircraft, 0.0F);
        }
        // Never in the air: only once it rests on the ground or water.
        if (hull.still < STILL_TICKS || !nearGround(aircraft) || !wantsOut(borya, aircraft, playerAboard)) return;

        BlockPos landing = landing(borya, aircraft);
        if (landing != null) {
            leave(borya);
            borya.setPos(landing.getX() + 0.5, landing.getY(), landing.getZ() + 0.5);
        } else if (!playerAboard && aircraft.isInWater()) {
            // Left afloat with no shore in reach. You are in this world: into the water beside it, he swims after you
            // on his own. Nobody to swim to (you are gone, or it was never his flight): dry land or home, never water.
            String tag = withTag(borya);
            boolean companionHere = tag != null
                    && borya.level().getPlayerByUUID(UUID.fromString(tag.substring(WITH.length()))) != null;
            leave(borya);
            if (!companionHere) {
                SeatOnLogout.toSafeGround(borya, aircraft.blockPosition(), "аппарат на воде, тебя в этом мире нет");
            }
        }
    }

    private boolean wantsOut(BoryaEntity borya, Entity aircraft, boolean playerAboard) throws ReflectiveOperationException {
        String tag = withTag(borya);
        if (tag == null) return true;
        // On the old seat order the first passenger steers: a player who boards after him could not fly it.
        if (aircraft.getControllingPassenger() == borya || armed(aircraft)) return true;
        if (playerAboard && freeSeats(aircraft) == 0 && onFootNearby(aircraft) > 0) return true;
        Player player = borya.level().getPlayerByUUID(UUID.fromString(tag.substring(WITH.length())));
        // Keep the seat while you are aboard or step out beside it for a moment.
        return player == null || player.getVehicle() != aircraft
                && player.distanceTo(aircraft) > FriendModules.integer(ID + ".leaveDistance", 3, 32);
    }

    private void leave(BoryaEntity borya) {
        borya.stopRiding();
        hulls.remove(borya);
        String tag = withTag(borya);
        if (tag != null) borya.removeTag(tag);
    }

    /** Off the aircraft by other means ({@link SeatOnLogout}): nothing left for the next tick to handle. */
    static void forget(BoryaEntity borya) {
        String tag = withTag(borya);
        if (tag != null) borya.removeTag(tag);
    }

    private static String withTag(BoryaEntity borya) {
        for (String tag : borya.getTags()) {
            if (tag.startsWith(WITH)) {
                try {
                    UUID.fromString(tag.substring(WITH.length()));
                    return tag;
                } catch (IllegalArgumentException ignored) {
                    // Ignore a malformed tag from edited entity data.
                }
            }
        }
        return null;
    }

    private static boolean aboardPlayer(Entity aircraft) {
        for (Entity passenger : aircraft.getPassengers()) {
            if (passenger instanceof Player) return true;
        }
        return false;
    }

    private int freeSeats(Entity aircraft) throws ReflectiveOperationException {
        return (Integer) passengerSpace.invoke(aircraft) - aircraft.getPassengers().size();
    }

    private static int onFootNearby(Entity aircraft) {
        AABB around = aircraft.getBoundingBox().inflate(FriendModules.integer(ID + ".boardDistance", 1, 8));
        return aircraft.level().getEntitiesOfClass(Player.class, around,
                player -> player.isAlive() && !player.isSpectator() && !player.isPassenger()).size();
    }

    private boolean armed(Entity aircraft) throws ReflectiveOperationException {
        if (!armedClass.isInstance(aircraft)) return false;
        Object mounted = weapons.invoke(aircraft);
        if (!(mounted instanceof Map<?, ?> slots)) return false;
        for (Object list : slots.values()) {
            if (list instanceof Collection<?> installed && !installed.isEmpty()) return true;
        }
        return false;
    }

    /** Resting on or just above the ground or water; together with the stillness count this means landed. */
    private static boolean nearGround(Entity aircraft) {
        if (aircraft.onGround() || aircraft.isInWater()) return true;
        AABB below = aircraft.getBoundingBox().move(0.0, -0.5, 0.0);
        return !aircraft.level().noCollision(aircraft, below) || aircraft.level().containsAnyLiquid(below);
    }

    /**
     * The nearest dry standable cell around the vehicle (at most 2 blocks below it), outside its hull, that Borya can
     * see from his seat.
     */
    static BlockPos landing(BoryaEntity borya, Entity aircraft) {
        Level level = borya.level();
        BlockPos origin = aircraft.blockPosition();
        AABB hull = aircraft.getBoundingBox().inflate(0.3);
        BlockPos landing = null;
        double nearest = (LANDING_REACH + 1) * (LANDING_REACH + 1);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-LANDING_REACH, -2, -LANDING_REACH),
                origin.offset(LANDING_REACH, 2, LANDING_REACH))) {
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
            AABB standing = borya.getBoundingBox().move(x - borya.getX(), y - borya.getY(), z - borya.getZ());
            if (standing.intersects(hull) || !level.noCollision(borya, standing)) continue;
            Vec3 landingHead = new Vec3(x, y + borya.getEyeHeight(), z);
            if (level.clip(new ClipContext(borya.getEyePosition(), landingHead,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, borya)).getType() != HitResult.Type.MISS) continue;
            landing = pos.immutable();
            nearest = distance;
        }
        return landing;
    }
}
