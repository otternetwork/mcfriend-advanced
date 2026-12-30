package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Fuel gone from his furnace: burnt by the furnace or taken by the player. */
class FuelTakenTest {
    @Test
    void aVanillaFurnaceLightingTheNextCoalIsNoTheft() {
        assertEquals(0, IronStock.fuelTaken(5, 4, 1, 1600));
        assertEquals(0, IronStock.fuelTaken(1, 0, 0, 1600));
    }

    @Test
    void aFurnaceWithAShortBurnTimeIsNoTheftEither() {
        assertEquals(0, IronStock.fuelTaken(5, 4, 1, 200));
        assertEquals(0, IronStock.fuelTaken(5, 4, 0, 40));
    }

    @Test
    void oneCoalTakenWhileTheFireBurnsDownIsNoticed() {
        assertEquals(1, IronStock.fuelTaken(5, 4, 800, 799));
        assertEquals(1, IronStock.fuelTaken(5, 4, 0, 0));
        // Right after lighting the fire is nearly full, but it was so at the last look too.
        assertEquals(1, IronStock.fuelTaken(5, 4, 1600, 1599));
    }

    @Test
    void theCoalJustLitIsNotCountedAsTaken() {
        assertEquals(3, IronStock.fuelTaken(5, 1, 1, 1600));
        assertEquals(2, IronStock.fuelTaken(5, 2, 1, 200));
    }

    /** The first look after loading only remembers what is there; the next one compares with that. */
    @Test
    void afterLoadingNobodyIsBlamed() {
        assertEquals(0, IronStock.fuelTaken(5, 5, 900, 900));
        assertEquals(0, IronStock.fuelTaken(5, 5, 900, 899));
    }

    @Test
    void addedFuelIsNoTheft() {
        assertEquals(0, IronStock.fuelTaken(2, 5, 900, 899));
    }
}
