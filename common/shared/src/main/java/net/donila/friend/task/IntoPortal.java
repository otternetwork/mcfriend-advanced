package net.donila.friend.task;

import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.move.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * He walks into the Nether portal a player he follows just went through ({@link NetherTrip}). The route ends on
 * the cell in front of the portal (routes keep out of portals, see Terrain.hurts); the last step into the portal is
 * a plain move, and if that does not get him in, a one-block hop to the portal's middle. The portal itself moves
 * him on his next tick.
 */
final class IntoPortal implements Task {
    static final int RANK = 18;
    // From this close (horizontally) he steps into the portal himself.
    static final double STEP_IN = 1.6;
    static final int STEP_TICKS = 40;
    static final int REAIM = 40;
    private int steps;
    private int aimIn;

    @Override
    public String name() {
        return "в портал за тобой";
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public String doing() {
        return this.steps > 0 ? "входит в портал" : "идёт к порталу";
    }

    @Override
    public boolean claims(BoryaEntity who) {
        return who.otherWorld().netherTrip().portalOpen(who) && !who.perished() && !who.inFaint() && !who.isSleeping();
    }

    @Override
    public void begin(BoryaEntity who) {
        this.steps = 0;
        this.aimIn = 0;
        who.stop();
        McFriend.LOGGER.info("Боря: иду к порталу {}", who.otherWorld().netherTrip().crossing().portal().toShortString());
    }

    @Override
    public void tick(BoryaEntity who) {
        NetherTrip trip = who.otherWorld().netherTrip();
        if (!(who.level() instanceof ServerLevel level) || trip.crossing() == null) {
            return;
        }

        BlockPos portal = trip.crossing().portal();
        if (!level.getBlockState(portal).is(Blocks.NETHER_PORTAL)) {
            trip.late(level, who, "портал погас");
            return;
        }

        Vec3 middle = Vec3.atBottomCenterOf(portal);
        double flat = Math.hypot(middle.x - who.getX(), middle.z - who.getZ());
        if (flat <= STEP_IN && Math.abs(middle.y - who.getY()) <= 1.2) {
            if (this.steps == 0) {
                who.stop();
            }

            who.getLookControl().setLookAt(middle.x, middle.y + 1.0, middle.z);
            who.getMoveControl().setWantedPosition(middle.x, middle.y, middle.z, 1.0);
            // A frame standing on the ground has its inside one block up.
            if (who.onGround() && middle.y - who.getY() > 0.6) {
                who.getJumpControl().jump();
            }

            if (++this.steps > STEP_TICKS) {
                this.steps = 1;
                who.teleportTo(middle.x, middle.y, middle.z);
                McFriend.LOGGER.info("Боря: в портал сам не шагнул — встаю в него, {}", portal.toShortString());
            }
        } else {
            this.steps = 0;
            if (who.tickCount >= this.aimIn) {
                this.aimIn = who.tickCount + REAIM;
                BlockPos front = front(level, portal, who);
                who.hurry(true);
                who.sendTo(front != null ? front : portal);
            }
        }
    }

    // The cell in front of the portal on either side, at its floor or one lower, nearest to him.
    private static BlockPos front(Level level, BlockPos portal, BoryaEntity who) {
        BlockState state = level.getBlockState(portal);
        Axis axis = state.hasProperty(NetherPortalBlock.AXIS) ? state.getValue(NetherPortalBlock.AXIS) : Axis.X;
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (side.getAxis() == axis) {
                continue;
            }

            for (int dy = 0; dy >= -1; dy--) {
                BlockPos cell = portal.relative(side).above(dy);
                double far = cell.distToCenterSqr(who.position());
                if (Terrain.standable(level, cell, who.getBbHeight()) && far < nearest) {
                    nearest = far;
                    best = cell;
                }
            }
        }

        return best;
    }

    @Override
    public void end(BoryaEntity who) {
        who.hurry(false);
        who.stop();
    }

    @Override
    public boolean done(BoryaEntity who) {
        return !who.otherWorld().netherTrip().portalOpen(who);
    }
}
