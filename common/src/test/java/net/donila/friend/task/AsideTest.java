package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.donila.friend.move.Danger;
import net.donila.friend.move.Hazard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** An enemy hits him while there is no route yet: he steps away instead of standing there. */
class AsideTest {
    @Test
    void withARouteNothingChanges() {
        assertEquals(Aside.Choice.NOTHING, Aside.choice(true, true, 100, 1.0, 0));
        assertEquals(Aside.Choice.NOTHING, Aside.choice(true, false, 100, 1.0, Aside.TIMES));
    }

    @Test
    void anEnemyOutOfReachIsNoReason() {
        assertEquals(Aside.Choice.NOTHING, Aside.choice(false, true, 100, Aside.NEAR + 0.1, 0));
        assertEquals(Aside.Choice.NOTHING, Aside.choice(false, false, 100, Aside.NEAR + 0.1, Aside.TIMES));
    }

    @Test
    void aShortSearchIsWaitedFor() {
        assertEquals(Aside.Choice.NOTHING, Aside.choice(false, true, Aside.WAIT - 1, 1.0, 0));
        assertEquals(Aside.Choice.STEP, Aside.choice(false, true, Aside.WAIT, 1.0, 0));
        assertTrue(Aside.WAIT < 10, "he moves within half a second");
    }

    @Test
    void aRefusedRouteIsNotWaitedFor() {
        assertEquals(Aside.Choice.STEP, Aside.choice(false, false, 0, 1.0, 0));
    }

    @Test
    void aRouteLostOnTheWayIsWaitedForFromThatMoment() {
        // Ordered at tick 0, on the way until tick 100, then he misses a jump and the walker searches again by itself.
        long justLost = Aside.waited(101, 0, -1000, 100);
        assertEquals(1, justLost);
        assertEquals(Aside.Choice.NOTHING, Aside.choice(false, true, justLost, 1.0, 0));
        long lostLongAgo = Aside.waited(100 + Aside.WAIT, 0, -1000, 100);
        assertEquals(Aside.Choice.STEP, Aside.choice(false, true, lostLongAgo, 1.0, 0));
        assertEquals(3, Aside.waited(103, 100, 50, 20));
        assertEquals(3, Aside.waited(103, 50, 100, 20));
    }

    @Test
    void besideYouWithoutARouteHeHasArrived() {
        assertTrue(Aside.arrived(2.5, false, true));
        assertTrue(Aside.arrived(1.6, true, false));
        assertFalse(Aside.arrived(2.5, true, true), "still on the way");
        assertFalse(Aside.arrived(2.5, false, false));
    }

    @Test
    void aLongWayWithARouteStartsTheCountAnew() {
        assertEquals(3, Aside.timesAfter(3, Aside.ROAD_AGAIN - 1));
        assertEquals(0, Aside.timesAfter(3, Aside.ROAD_AGAIN));
    }

    @Test
    void afterAFewTimesTheNextPlanComes() {
        assertEquals(Aside.Choice.STEP, Aside.choice(false, true, Aside.WAIT, 1.0, Aside.TIMES - 1));
        assertEquals(Aside.Choice.GIVE_UP, Aside.choice(false, true, Aside.WAIT, 1.0, Aside.TIMES));
        assertEquals(Aside.Choice.GIVE_UP, Aside.choice(false, false, 0, 1.0, Aside.TIMES));
    }

    @Test
    void heGoesAroundOnTheSideWithGround() {
        assertEquals("left", Aside.side(0.5, 3.0, "left", 2.0, "right"));
        assertEquals("right", Aside.side(0.5, 2.0, "left", 3.0, "right"));
        assertEquals("left", Aside.side(0.5, 2.0, "left", 2.0, "right"));
        // The better side is water: the other one, if it is still better than straight on.
        assertEquals("left", Aside.side(0.5, 2.0, "left", 3.0, null));
        assertNull(Aside.side(0.5, 0.4, "left", 3.0, null));
        assertNull(Aside.side(0.5, 2.0, null, 3.0, null));
        assertNull(Aside.side(3.0, 3.0, "left", 2.0, "right"));
    }

    /** Dry ground at y 63 around a pool of water; the pool's own cells are no ground. */
    private static List<BlockPos> shore(BlockPos you, Predicate<BlockPos> water) {
        List<BlockPos> dry = new ArrayList<>();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                BlockPos cell = new BlockPos(you.getX() + dx, 63, you.getZ() + dz);
                int flat = dx * dx + dz * dz;
                if (flat >= 1 && flat <= 16 && !water.test(cell)) {
                    dry.add(cell);
                }
            }
        }

        return dry;
    }

    @Test
    void youInALakeHePicksTheShoreAwayFromTheEnemy() {
        // Case A: the pool is x -157..-153, z -112..-104, the enemy comes along the shore from the north.
        BlockPos you = new BlockPos(-157, 62, -108);
        Predicate<BlockPos> water = c -> c.getX() >= -157 && c.getX() <= -153 && c.getZ() >= -112 && c.getZ() <= -104;
        Danger angry = new Danger(List.of(new Vec3(-159.5, 63.0, -110.5)));
        BlockPos place = Aside.place(null, null, shore(you, water), cell -> true, you, angry);
        assertFalse(water.test(place));
        assertTrue(Aside.away(place, you, angry));
        assertTrue(place.getZ() > you.getZ(), "south of you, the enemy is in the north");
        assertEquals(place, Aside.place(null, place, shore(you, water), cell -> true, you, angry));
    }

    @Test
    void youOnTheBottomOfASmallPoolHeStandsOnTheOtherSide() {
        // Case B: pool 3x3, 2 deep, the enemy on the north shore.
        BlockPos you = new BlockPos(-158, 61, -108);
        Predicate<BlockPos> water = c -> Math.abs(c.getX() + 158) <= 1 && Math.abs(c.getZ() + 108) <= 1;
        Danger angry = new Danger(List.of(new Vec3(-157.5, 63.0, -110.5)));
        BlockPos place = Aside.place(null, null, shore(you, water), cell -> true, you, angry);
        assertEquals(new BlockPos(-158, 63, -104), place);
    }

    @Test
    void whereHeStandsNowMayOrMayNotDo() {
        assertFalse(Aside.mayStay(1.0, 2.5), "on the enemy's side and within its reach");
        assertTrue(Aside.mayStay(2.5, 1.0));
        assertTrue(Aside.mayStay(Aside.NEAR + 0.1, 5.0));
    }

    @Test
    void theUsualPlaceBehindYouStaysFirstWhileHeCanGetThere() {
        BlockPos you = new BlockPos(0, 63, 0);
        BlockPos usual = new BlockPos(0, 63, 2);
        BlockPos side = new BlockPos(3, 63, 0);
        Danger angry = new Danger(List.of(new Vec3(0.5, 63.0, -4.5)));
        assertEquals(usual, Aside.place(usual, side, List.of(side, usual), cell -> true, you, angry));
        assertEquals(side, Aside.place(usual, null, List.of(side, usual), side::equals, you, angry));
        assertEquals(usual, Aside.place(usual, null, List.of(side), cell -> false, you, angry));
        assertNull(Aside.place(null, null, List.of(), cell -> true, you, angry));
    }

    @Test
    void withoutAPlaceAwayFromTheEnemyTheNearestDryOneCounts() {
        BlockPos you = new BlockPos(0, 62, 0);
        BlockPos near = new BlockPos(-2, 64, 0);
        BlockPos far = new BlockPos(-4, 64, 0);
        Danger angry = new Danger(List.of(new Vec3(-7.5, 64.0, 0.5)));
        BlockPos place = Aside.place(null, null, List.of(far, near), cell -> true, you, angry);
        assertEquals(near, place);
        assertFalse(Aside.away(place, you, angry));
    }

    @Test
    void acrossWaterIsNotReachedOnDryGround() {
        BlockPos you = new BlockPos(0, 63, 0);
        // Water at x 0 divides the ground; behind it the ground is not reached. One step up at x -3.
        Aside.Ground ground = (x, z, y) -> x == 0 ? null : new BlockPos(x, x == -3 ? 64 : 63, z);
        Set<BlockPos> dry = Aside.dryAround(new BlockPos(-5, 63, 0), you, 6, ground);
        assertTrue(dry.contains(new BlockPos(-1, 63, 4)));
        assertFalse(dry.contains(new BlockPos(1, 63, 0)));
    }

    @Test
    void theNearestOfAllEnemiesCountsAndBadCellsAreNoPlace() {
        Danger two = new Danger(List.of(new Vec3(0.5, 64.0, 0.5), new Vec3(8.5, 64.0, 0.5)));
        BlockPos water = new BlockPos(4, 64, 6);
        Hazard hazard = Aside.hazard(two, water::equals);
        assertEquals(4, hazard.body(new BlockPos(4, 64, 0)));
        assertEquals(1, hazard.body(new BlockPos(7, 64, 0)));
        assertEquals(0, hazard.body(water));
        assertTrue(hazard.toll(water, 1.0) > hazard.toll(new BlockPos(1, 64, 0), 1.0));
    }
}
