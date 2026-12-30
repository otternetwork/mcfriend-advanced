package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Fuel gone from his furnace: burnt by the furnace or taken by the player. */
class FuelTakenTest {
    /** The furnace tells how long its fire still burns. */
    private static int taken(int wasFuel, int fuel, int wasBurns, long elapsed, int burns) {
        return IronStock.fuelTaken(wasFuel, fuel, wasBurns, elapsed, burns, false);
    }

    @Test
    void aVanillaFurnaceLightingTheNextCoalIsNoTheft() {
        assertEquals(0, taken(5, 4, 0, 1, 1600));
        assertEquals(0, taken(4, 3, 1600, 1600, 1600));
    }

    @Test
    void aFurnaceWithAShortBurnTimeIsNoTheftEither() {
        assertEquals(0, taken(5, 4, 200, 200, 200));
        assertEquals(0, taken(5, 4, 0, 500, 40));
    }

    @Test
    void oneCoalTakenMidBurnIsNoticed() {
        assertEquals(1, taken(5, 4, 1600, 300, 1300));
        // The look may fall a tick or two beside the furnace's own tick.
        assertEquals(1, taken(5, 4, 1600, 300, 1302));
        assertEquals(1, taken(5, 4, 0, 300, 0));
    }

    @Test
    void theCoalJustLitIsNotCountedAsTaken() {
        assertEquals(3, taken(5, 1, 1600, 1600, 1600));
        assertEquals(2, taken(5, 2, 200, 200, 200));
    }

    /** Every drop is the new baseline: after the first one the fire is full again. */
    @Test
    void twoPiecesLitOneAfterTheOtherAreNoTheft() {
        assertEquals(0, taken(5, 4, 30, 30, 200));
        assertEquals(0, taken(4, 3, 200, 200, 200));
        assertEquals(1, taken(3, 2, 200, 50, 150));
    }

    /** The first look after loading only sets the baseline, in the middle of a fire too. */
    @Test
    void afterLoadingNobodyIsBlamed() {
        assertEquals(0, taken(5, 5, 900, 0, 900));
        assertEquals(0, taken(5, 4, 900, 900, 1600));
        assertEquals(1, taken(5, 4, 900, 100, 800));
    }

    @Test
    void aBurningFurnaceThatDoesNotTellItsBurnTimeMayHaveBurntOne() {
        assertEquals(0, IronStock.fuelTaken(5, 4, 0, 100, 0, true));
        assertEquals(2, IronStock.fuelTaken(5, 2, 0, 100, 0, true));
    }
}
