package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SmelterWaitTest {
    private static final int LIMIT = SmelterWait.LOCKED_LIMIT;

    @Test
    void anOpenFurnaceIsUsedUnlessLeftBehind() {
        assertEquals(SmelterWait.USE, SmelterWait.decide(true, false, true, false, LIMIT));
        assertEquals(SmelterWait.USE, SmelterWait.decide(true, false, false, false, 0));
    }

    @Test
    void aFurnaceLeftBehindIsForgottenEvenWhenItsChunkIsLoaded() {
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, false, true, true, 0));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, false, false, true, 0));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(false, false, true, true, 0));
    }

    @Test
    void withNothingOfHisInsideThereIsNothingToWaitFor() {
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, true, false, false, 0));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(false, false, false, false, 0));
    }

    @Test
    void aLockedFurnaceIsWaitedForOneDayEvenLeftBehind() {
        assertEquals(SmelterWait.WAIT, SmelterWait.decide(true, true, true, false, LIMIT - 1));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, true, true, false, LIMIT));
        assertEquals(SmelterWait.WAIT, SmelterWait.decide(true, true, true, true, LIMIT - 1));
        assertEquals(SmelterWait.FORGET, SmelterWait.decide(true, true, true, true, LIMIT));
    }

    @Test
    void anUnloadedFurnaceIsWaitedForUnlessLeftBehind() {
        assertEquals(SmelterWait.WAIT, SmelterWait.decide(false, false, true, false, LIMIT));
    }

    @Test
    void atHomeAFurnaceFartherThanTheLimitIsLeftBehind() {
        assertTrue(SmelterWait.leftBehind(5.0, 273.0, 273.0));
        assertTrue(SmelterWait.leftBehind(48.0, 60.0, 100.0));
        assertTrue(SmelterWait.leftBehind(0.0, 48.5, 48.5));
        assertFalse(SmelterWait.leftBehind(0.0, 48.0, 48.0));
    }

    @Test
    void awayFromHomeOrBesideTheFurnaceItIsNotLeftBehind() {
        assertFalse(SmelterWait.leftBehind(48.5, 273.0, 273.0));
        assertFalse(SmelterWait.leftBehind(273.0, 2.0, 273.0));
        assertFalse(SmelterWait.leftBehind(47.0, 2.0, 49.0));
    }
}
