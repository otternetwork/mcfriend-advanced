package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class IronDebtTest {
    @Test
    void ironThePlayerPutAwayIsNotCreatedAgain() {
        assertEquals(0, IronStock.compensation(IronStock.What.ORE, 0, 0));
        assertEquals(4, IronStock.compensation(IronStock.What.INGOT, 4, 0));
    }

    @Test
    void ironTakenBackFromThePlayerBecomesIngots() {
        assertEquals(6, IronStock.compensation(IronStock.What.ORE, 0, 6));
        assertEquals(5, IronStock.compensation(IronStock.What.INGOT, 3, 2));
    }

    @Test
    void fuelTakenBackGivesNoIron() {
        assertEquals(4, IronStock.compensation(IronStock.What.FUEL, 4, 3));
    }
}
