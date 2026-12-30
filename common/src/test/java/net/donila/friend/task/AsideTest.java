package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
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
