package net.donila.friend.talk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ModPausesTest {
    @Test
    void everyAcceptedPingIsAnswered() {
        // PingWheelModule accepts a ping every 60 ticks.
        for (String line : new String[]{"pingwheel_ack", "pingwheel_refuse", "pingwheel_ore"}) {
            assertEquals(60L, ModPauses.ticks(line), line);
        }
    }

    @Test
    void storageDepositsStayRare() {
        assertTrue(ModPauses.ticks("ae2_deposit") >= 24000L);
        assertTrue(ModPauses.ticks("rs_deposit") >= 24000L);
    }

    @Test
    void otherLinesKeepTheirOwnPause() {
        assertEquals(0L, ModPauses.ticks("mine_nether_return"));
    }
}
