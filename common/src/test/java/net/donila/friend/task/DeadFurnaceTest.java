package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DeadFurnaceTest {
    private static final String BUCKET = "minecraft:bucket";
    private static final String EMPTY = "minecraft:air";

    // A bucket in the fuel slot, 3 ore left, coal in the bag and in the chest.
    private static DeadFurnace.Seen bucket() {
        return new DeadFurnace.Seen(BUCKET, 1, 3, 0, 0, false, false, 2, true, true);
    }

    // An empty fuel slot, 3 ore left, no fuel anywhere.
    private static DeadFurnace.Seen noFuel() {
        return new DeadFurnace.Seen(EMPTY, 0, 3, 0, 0, false, true, 0, false, true);
    }

    @Test
    void anEmptyFurnaceIsForgottenBurningOrNot() {
        assertEquals(DeadFurnace.FORGET, DeadFurnace.decide(0, 0, 0, 3, true));
        assertEquals(DeadFurnace.FORGET, DeadFurnace.decide(500, 0, 0, 3, true));
    }

    @Test
    void aBurningFurnaceIsLeftToTheNormalBatch() {
        assertEquals(DeadFurnace.BURNS, DeadFurnace.decide(1, 3, 2, 5, true));
    }

    @Test
    void readyIngotsAreTakenOnlyWhenHisAndTheBagHasRoom() {
        assertEquals(DeadFurnace.TAKE, DeadFurnace.decide(0, 5, 1, 6, true));
        assertEquals(DeadFurnace.WAIT, DeadFurnace.decide(0, 5, 1, 6, false));
        assertEquals(DeadFurnace.WAIT, DeadFurnace.decide(0, 5, 4, 0, true));
    }

    @Test
    void oreAloneStaysInside() {
        assertEquals(DeadFurnace.WAIT, DeadFurnace.decide(0, 3, 0, 3, true));
    }

    @Test
    void nothingChangedMeansNoNewTry() {
        assertFalse(DeadFurnace.retry(bucket(), bucket()));
        assertFalse(DeadFurnace.retry(noFuel(), noFuel()));
    }

    @Test
    void moreFuelDoesNotHelpWhileTheSlotIsBlocked() {
        assertFalse(DeadFurnace.retry(bucket(), new DeadFurnace.Seen(BUCKET, 1, 3, 0, 0, false, false, 64, true, true)));
    }

    @Test
    void aChangedSlotOrContentIsANewTry() {
        assertTrue(DeadFurnace.retry(bucket(), new DeadFurnace.Seen(EMPTY, 0, 3, 0, 0, false, true, 2, true, true)));
        assertTrue(DeadFurnace.retry(bucket(), new DeadFurnace.Seen(BUCKET, 1, 2, 0, 0, false, false, 2, true, true)));
        assertTrue(DeadFurnace.retry(bucket(), new DeadFurnace.Seen(BUCKET, 1, 3, 1, 0, false, false, 2, true, true)));
    }

    @Test
    void newFuelInTheBagOrTheChestIsANewTry() {
        assertTrue(DeadFurnace.retry(noFuel(), new DeadFurnace.Seen(EMPTY, 0, 3, 0, 0, false, true, 1, false, true)));
        assertTrue(DeadFurnace.retry(noFuel(), new DeadFurnace.Seen(EMPTY, 0, 3, 0, 0, false, true, 0, true, true)));
    }

    // The stick in the slot burned out, the coal was in the home chest from the start, none in the bag.
    @Test
    void coalThatWasInTheChestFromTheStartIsFetched() {
        DeadFurnace.Seen stickBurnedOut = new DeadFurnace.Seen(EMPTY, 0, 3, 0, 0, false, true, 0, true, true);
        assertTrue(DeadFurnace.retry(stickBurnedOut, stickBurnedOut));
    }

    // MakesThings leaves the chest it could not reach out of chestFuel.
    @Test
    void coalInAChestHeCannotReachIsNoNewTry() {
        DeadFurnace.Seen before = new DeadFurnace.Seen(EMPTY, 0, 3, 0, 0, false, true, 0, true, true);
        assertFalse(DeadFurnace.retry(before, new DeadFurnace.Seen(EMPTY, 0, 3, 0, 0, false, true, 0, false, true)));
    }

    @Test
    void chestFuelDoesNotHelpWhenTheFuelInTheBagDidNot() {
        DeadFurnace.Seen before = new DeadFurnace.Seen(EMPTY, 0, 3, 0, 0, false, true, 4, true, true);
        assertFalse(DeadFurnace.retry(before, before));
    }

    // Logs are the only fuel and their planks do not fit into the full bag; the same logs are there later.
    @Test
    void logsHeCannotSawWaitForRoomInTheBag() {
        DeadFurnace.Seen logs = new DeadFurnace.Seen(EMPTY, 0, 0, 0, 0, false, true, 128, true, false);
        assertFalse(DeadFurnace.retry(logs, logs));
        assertFalse(DeadFurnace.heatsAgain(false, false, logs));
        assertTrue(DeadFurnace.heatsAgain(false, true, logs));
    }

    // The player took the 32 logs (128 planks) and gave 16 coal: a smaller number, but it burns.
    @Test
    void coalInsteadOfLogsHeCannotSawIsANewTry() {
        DeadFurnace.Seen logs = new DeadFurnace.Seen(EMPTY, 0, 0, 0, 0, false, true, 128, false, false);
        DeadFurnace.Seen coal = new DeadFurnace.Seen(EMPTY, 0, 0, 0, 0, false, true, 16, false, false);
        assertFalse(DeadFurnace.retry(logs, coal));
        assertTrue(DeadFurnace.heatsAgain(false, true, coal));
    }

    @Test
    void fuelInTheBagDoesNotHelpABlockedOrBurningFurnace() {
        assertFalse(DeadFurnace.heatsAgain(false, true, bucket()));
        DeadFurnace.Seen burns = new DeadFurnace.Seen(EMPTY, 0, 3, 0, 0, true, true, 4, false, true);
        assertFalse(DeadFurnace.heatsAgain(false, true, burns));
    }

    @Test
    void fuelThatWasInTheBagAndDidNotHelpIsNoNewTry() {
        assertFalse(DeadFurnace.heatsAgain(true, true, noFuel()));
    }

    @Test
    void whileTheFireBurnsAFullBagIsNotHelpedByFuel() {
        DeadFurnace.Seen full = new DeadFurnace.Seen(EMPTY, 0, 3, 2, 2, true, true, 0, true, false);
        assertFalse(DeadFurnace.retry(full, full));
    }

    @Test
    void aFullBagWaitsForRoomAndNotForMoreIngots() {
        DeadFurnace.Seen full = new DeadFurnace.Seen(BUCKET, 1, 3, 2, 2, false, false, 0, false, false);
        assertFalse(DeadFurnace.retry(full, new DeadFurnace.Seen(BUCKET, 1, 2, 3, 3, false, false, 0, false, false)));
        assertTrue(DeadFurnace.retry(full, new DeadFurnace.Seen(BUCKET, 1, 3, 2, 2, false, false, 0, false, true)));
    }
}
