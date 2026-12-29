package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SmelterWaitTest {
    private static final int LIMIT = SmelterWait.LOCKED_LIMIT;

    @Test
    void anOpenFurnaceIsUsedNearHomeOrWhileHeIsAway() {
        assertEquals(SmelterWait.USE, SmelterWait.decide(true, false, true, true, 48.0, LIMIT));
        assertEquals(SmelterWait.USE, SmelterWait.decide(true, false, true, false, 500.0, LIMIT));
        assertEquals(SmelterWait.USE, SmelterWait.decide(true, false, false, false, 0.0, 0));
    }

    @Test
    void anOpenFurnaceFarFromHomeIsForgottenAtHomeEvenWhenItsChunkIsLoaded() {
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, false, true, true, 273.0, 0));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, false, true, true, 48.5, 0));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, false, false, true, 273.0, 0));
    }

    @Test
    void aLockedFurnaceFarFromHomeStillWaitsItsDay() {
        assertEquals(SmelterWait.WAIT, SmelterWait.decide(true, true, true, true, 273.0, LIMIT - 1));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, true, true, true, 273.0, LIMIT));
    }

    @Test
    void heIsAtHomeWhenHomeIsNearAndNearerThanTheFurnace() {
        assertTrue(SmelterWait.atHome(5.0, 273.0));
        assertTrue(SmelterWait.atHome(48.0, 273.0));
        assertFalse(SmelterWait.atHome(48.5, 273.0));
        assertFalse(SmelterWait.atHome(47.0, 2.0));
    }

    @Test
    void withNothingOfHisInsideThereIsNothingToWaitFor() {
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, true, false, true, 5.0, 0));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(false, false, false, false, 5.0, 0));
    }

    @Test
    void aLockedFurnaceIsWaitedForOneDay() {
        assertEquals(SmelterWait.WAIT, SmelterWait.decide(true, true, true, true, 5.0, LIMIT - 1));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, true, true, true, 5.0, LIMIT));
    }

    @Test
    void anUnloadedFurnaceIsForgottenOnlyAtAnotherHome() {
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(false, false, true, true, 200.0, 0));
        assertEquals(SmelterWait.WAIT, SmelterWait.decide(false, false, true, false, 200.0, 0));
        assertEquals(SmelterWait.WAIT, SmelterWait.decide(false, false, true, true, 48.0, LIMIT));
        assertEquals(SmelterWait.WAIT, SmelterWait.decide(false, false, true, false, 10.0, LIMIT));
    }
}
