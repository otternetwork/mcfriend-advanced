package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CombatIntegrationsTest {
    @Test
    void absoluteRangeReplacesTheUsualReach() {
        assertEquals(3.5, CombatIntegrations.weaponReach(3.5, Double.NaN, 2.6));
        assertEquals(3.5, CombatIntegrations.weaponReach(3.5, 1.0, 2.6));
    }

    @Test
    void bonusIsAddedToTheUsualReach() {
        assertEquals(3.6, CombatIntegrations.weaponReach(0, 1.0, 2.6), 1.0E-9);
        assertEquals(3.0, CombatIntegrations.weaponReach(0, 0, 3.0));
        assertEquals(7.0, CombatIntegrations.weaponReach(0, 20.0, 2.6));
    }

    @Test
    void noRangeAtAllMeansNoWeaponOfTheMod() {
        assertEquals(0.0, CombatIntegrations.weaponReach(0, Double.NaN, 2.6));
    }
}
