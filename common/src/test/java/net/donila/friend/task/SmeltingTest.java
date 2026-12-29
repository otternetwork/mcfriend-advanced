package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.donila.friend.GameBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** How much of a furnace still belongs to an order: ownInput(expected, ready, waiting, made). */
class SmeltingTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void withoutThePlayerEverythingIsHis() {
        assertEquals(8, Smelting.ownInput(8, 0, 8, 1));
        assertEquals(5, Smelting.ownInput(8, 3, 5, 1));
        assertEquals(0, Smelting.ownInput(8, 8, 0, 1));
    }

    @Test
    void oreThePlayerAddedStaysInside() {
        // Added before anything was smelted, after 3 were, and after all of his were.
        assertEquals(8, Smelting.ownInput(8, 0, 18, 1));
        assertEquals(5, Smelting.ownInput(8, 3, 15, 1));
        assertEquals(0, Smelting.ownInput(8, 8, 10, 1));
        assertEquals(0, Smelting.ownInput(8, 12, 6, 1));
    }

    @Test
    void neverMoreThanThereIsAfterThePlayerTookSome() {
        assertEquals(2, Smelting.ownInput(8, 3, 2, 1));
        assertEquals(5, Smelting.ownInput(8, 0, 5, 1));
        assertEquals(0, Smelting.ownInput(8, 0, 0, 1));
    }

    @Test
    void severalOutputsFromOneInputAreRoundedUp() {
        assertEquals(4, Smelting.ownInput(8, 0, 10, 2));
        assertEquals(3, Smelting.ownInput(8, 2, 10, 2));
        assertEquals(3, Smelting.ownInput(8, 3, 10, 2));
        assertEquals(1, Smelting.ownInput(8, 7, 10, 2));
    }

    @Test
    void withAFullBagTheRestIsStillExpected() {
        assertEquals(6, Smelting.stillExpected(8, 2, 0, 1));
        assertEquals(3, Smelting.stillExpected(8, 3, 2, 1));
        assertEquals(2, Smelting.stillExpected(8, 2, 2, 2));
        assertEquals(0, Smelting.stillExpected(8, 3, 5, 1));
        assertEquals(0, Smelting.stillExpected(8, 3, 3, 2));
    }
}
