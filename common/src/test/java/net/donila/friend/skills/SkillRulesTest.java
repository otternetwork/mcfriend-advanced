package net.donila.friend.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.donila.friend.GameBootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the server sells through the general buy message. */
class SkillRulesTest {
    private static final int POINTS = 3;

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @BeforeEach
    @AfterEach
    void newWorld() {
        WorldSkills.resetClient();
    }

    @Test
    void homeSkillsHaveTheirOwnMessage() {
        BoryaProgress.addPoints(POINTS);
        for (int index = 0; index < BoryaSkills.homeSkillCount(); index++) {
            assertFalse(SkillRules.buy(OpenSkills.BORYA, BoryaSkills.homeSkill(index)), BoryaSkills.homeSkill(index));
        }
        assertEquals(POINTS, BoryaProgress.points());
    }

    @Test
    void anOrdinarySkillOfTheBranchIsSold() {
        BoryaProgress.addPoints(POINTS);
        assertTrue(SkillRules.buy(OpenSkills.BORYA, BoryaSkills.THICK_FUR));
        assertEquals(POINTS - 1, BoryaProgress.points());
    }
}
