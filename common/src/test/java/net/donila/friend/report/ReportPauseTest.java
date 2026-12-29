package net.donila.friend.report;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportPauseTest {
    private static final UUID ALEX = new UUID(1L, 2L);
    private static final UUID SAM = new UUID(3L, 4L);

    @Test
    void oneReportInTenSecondsForEachPlayer() {
        ReportPause pause = new ReportPause();
        // System.nanoTime can be negative.
        assertTrue(pause.allows(ALEX, -5_000L));
        assertFalse(pause.allows(ALEX, 4_999L));
        assertTrue(pause.allows(SAM, 4_999L));
        assertTrue(pause.allows(ALEX, 5_000L), "a refused try doesn't start the ten seconds anew");
        assertFalse(pause.allows(ALEX, 5_001L));
    }

    @Test
    void leavingThePlayerForgets() {
        ReportPause pause = new ReportPause();
        assertTrue(pause.allows(ALEX, 0L));
        pause.forget(ALEX);
        assertTrue(pause.allows(ALEX, 1L));
    }
}
