package net.donila.friend.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class LyingBodyTest {
    private static final Vec3 WHERE = new Vec3(10.5, 64.0, -3.5);
    private static final double STANDING_EYES = 1.53;
    private static final double REACH = 3.0;

    /** Взгляд из {@code eyes} в точку {@code along} блоков к голове и {@code aside} вбок от его места. */
    private static Vec3 look(Direction headTo, Vec3 eyes, double along, double aside, double reach) {
        Direction side = headTo.getClockWise();
        Vec3 aim = WHERE.add(headTo.getStepX() * along + side.getStepX() * aside, 0.0,
            headTo.getStepZ() * along + side.getStepZ() * aside);
        AABB body = LyingBody.box(WHERE, headTo, STANDING_EYES);
        return LyingBody.hit(body, eyes, aim.subtract(eyes).normalize(), reach);
    }

    @Test
    void bodyLiesFromFeetToHead() {
        AABB south = LyingBody.box(WHERE, Direction.SOUTH, STANDING_EYES);
        assertEquals(-3.5 - 1.43, south.minZ, 1.0E-6);
        assertEquals(-3.5 + 0.57, south.maxZ, 1.0E-6);
        assertEquals(10.5 - 0.45, south.minX, 1.0E-6);
        assertEquals(10.5 + 0.45, south.maxX, 1.0E-6);
        AABB west = LyingBody.box(WHERE, Direction.WEST, STANDING_EYES);
        assertEquals(10.5 - 0.57, west.minX, 1.0E-6);
        assertEquals(10.5 + 1.43, west.maxX, 1.0E-6);
        assertEquals(64.25, west.maxY, 1.0E-6);
    }

    @Test
    void legsBellyAndHeadAreHitInEveryDirection() {
        for (Direction headTo : Direction.Plane.HORIZONTAL) {
            Direction side = headTo.getClockWise();
            Vec3 eyes = WHERE.add(side.getStepX() * 1.5, 1.62, side.getStepZ() * 1.5);
            for (double along : new double[]{-1.3, -0.6, 0.0, 0.5}) {
                assertNotNull(look(headTo, eyes, along, 0.0, REACH), headTo + " " + along);
            }
        }
    }

    @Test
    void grassBesideTheBodyIsNotHit() {
        for (Direction headTo : Direction.Plane.HORIZONTAL) {
            Direction side = headTo.getClockWise();
            Vec3 eyes = WHERE.add(side.getStepX() * 1.5, 1.62, side.getStepZ() * 1.5);
            assertNull(look(headTo, eyes, -0.6, 0.8, REACH));
            assertNull(look(headTo, eyes, 1.2, 0.0, REACH));
            assertNull(look(headTo, eyes, -2.0, 0.0, REACH));
        }
    }

    @Test
    void outOfReachIsNotHit() {
        Vec3 eyes = WHERE.add(4.0, 1.62, 0.0);
        assertNull(look(Direction.SOUTH, eyes, -0.6, 0.0, REACH));
        assertNotNull(look(Direction.SOUTH, eyes, -0.6, 0.0, 5.0));
    }

    @Test
    void eyesInsideTheBodyHitAtOnce() {
        Vec3 eyes = WHERE.add(0.0, 0.1, 0.0);
        assertEquals(eyes, LyingBody.hit(LyingBody.box(WHERE, Direction.EAST, STANDING_EYES), eyes,
            new Vec3(1.0, 0.0, 0.0), REACH));
    }
}
