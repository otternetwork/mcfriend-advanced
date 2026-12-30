package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WarmTimesTest {
    private static final long DAY = 24000L;
    private static final long EVENING = 11000L;
    private static final long NOON = 6000L;

    @Test
    void goesOnlyInTheEveningWhenItIsDry() {
        WarmTimes times = new WarmTimes();
        assertFalse(times.mayGo(NOON, 0L, false));
        assertFalse(times.mayGo(10499L, 0L, false));
        assertTrue(times.mayGo(10500L, 0L, false));
        assertTrue(times.mayGo(12000L, 0L, false));
        assertFalse(times.mayGo(12001L, 0L, false));
        assertTrue(times.mayGo(5 * DAY + EVENING, 0L, false));
    }

    @Test
    void sitsOncePerEvening() {
        WarmTimes times = new WarmTimes();
        times.sat(EVENING, 1000L, false);
        assertFalse(times.mayGo(EVENING, 1000L + WarmTimes.BETWEEN, false));
        assertTrue(times.mayGo(DAY + EVENING, 1000L + DAY, false));
    }

    @Test
    void sitsOncePerSpellOfBadWeather() {
        WarmTimes times = new WarmTimes();
        times.weather(true, 1000L);
        assertTrue(times.mayGo(NOON, 1000L, true));
        times.sat(NOON, 1000L, true);
        for (long now = 1000L; now <= 10000L; now += 20L) {
            times.weather(true, now);
        }

        assertFalse(times.mayGo(NOON, 10000L, true));
        times.weather(true, 10000L + WarmTimes.NEW_SPELL);
        assertFalse(times.mayGo(NOON, 10000L + WarmTimes.NEW_SPELL, true), "a short break is the same spell");
        times.weather(true, 11000L + 2 * WarmTimes.NEW_SPELL);
        assertTrue(times.mayGo(NOON, 11000L + 2 * WarmTimes.NEW_SPELL, true));
    }

    @Test
    void aRainyEveningIsUsedUpByOneSitting() {
        WarmTimes times = new WarmTimes();
        times.weather(true, 1000L);
        times.sat(EVENING, 1000L, true);
        assertFalse(times.mayGo(EVENING, 1000L + WarmTimes.BETWEEN, true));
        assertFalse(times.mayGo(EVENING, 1000L + WarmTimes.BETWEEN, false));
    }

    @Test
    void restsBetweenTwoSittings() {
        WarmTimes times = new WarmTimes();
        times.weather(true, 1000L);
        times.sat(NOON, 1000L, true);
        assertFalse(times.mayGo(EVENING, 1000L + WarmTimes.BETWEEN - 1L, false));
        assertTrue(times.mayGo(EVENING, 1000L + WarmTimes.BETWEEN, false));
    }

    @Test
    void triesOnceMoreAfterAFailure() {
        WarmTimes times = new WarmTimes();
        times.failed(EVENING, 1000L, false);
        assertFalse(times.mayGo(EVENING, 1000L + WarmTimes.AGAIN - 1L, false));
        assertTrue(times.mayGo(EVENING, 1000L + WarmTimes.AGAIN, false));
        times.failed(EVENING, 2200L, false);
        assertFalse(times.mayGo(EVENING, 2200L + WarmTimes.AGAIN, false));
    }

    @Test
    void yesterdaysFailureDoesNotCount() {
        WarmTimes times = new WarmTimes();
        times.failed(EVENING, 1000L, false);
        times.failed(DAY + EVENING, 1000L + DAY, false);
        assertTrue(times.mayGo(DAY + EVENING, 1000L + DAY + WarmTimes.AGAIN, false));
    }

    @Test
    void findingNoFireIsNotAFailure() {
        WarmTimes times = new WarmTimes();
        long now = 1000L;
        for (int i = 0; i < 5; i++) {
            times.nothing(now);
            assertFalse(times.mayGo(EVENING, now, false));
            now += WarmTimes.AGAIN;
            assertTrue(times.mayGo(EVENING, now, false));
        }
    }
}
