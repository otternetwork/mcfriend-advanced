package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.donila.friend.home.HomeGuess;
import net.donila.friend.home.HomeMemory;
import org.junit.jupiter.api.Test;

/** Whose rights count on colony land: the giver of an order, else the owner of his home, else who called him along. */
class ColonyPersonTest {
    private static final UUID BORYA = new UUID(0L, 1L);
    private static final UUID OWNER = new UUID(0L, 2L);
    private static final UUID GIVER = new UUID(0L, 3L);
    private static final UUID CAMPER = new UUID(0L, 4L);
    private static final UUID CALLER = new UUID(0L, 5L);

    private static HomeMemory.Home home(UUID owner) {
        return new HomeMemory.Home(
            0.5, 0.5, 60, 70, new float[0], new float[0], HomeGuess.Tier.HOME, 1.0, true, 0L, owner
        );
    }

    @Test
    void anOrderIsDoneForItsGiver() {
        assertEquals(GIVER, ColonyPerson.of(GIVER, BORYA, OWNER));
        assertEquals(GIVER, ColonyPerson.of(GIVER, BORYA, ColonyPerson.UNKNOWN));
    }

    @Test
    void ownWorkIsDoneForTheOwnerOfHisHome() {
        assertEquals(OWNER, ColonyPerson.of(null, BORYA, OWNER));
        assertEquals(OWNER, ColonyPerson.of(BORYA, BORYA, OWNER));
    }

    @Test
    void withoutAnOwnerOwnWorkIsDoneForWhoCalledHimAlong() {
        assertEquals(CALLER, ColonyPerson.ownWork(ColonyPerson.homeOwner(null, null), CALLER));
        assertEquals(CALLER, ColonyPerson.ownWork(ColonyPerson.homeOwner(home(null), null), CALLER));
        assertEquals(OWNER, ColonyPerson.ownWork(ColonyPerson.homeOwner(home(OWNER), null), CALLER));
    }

    /** Homeless and called by nobody: whoever stands nearby, his rights don't open the colony (ColonyRightsTest). */
    @Test
    void withoutAnOwnerAndACallerThePersonIsUnknown() {
        assertEquals(ColonyPerson.UNKNOWN, ColonyPerson.ownWork(ColonyPerson.homeOwner(null, null), null));
        assertEquals(ColonyPerson.UNKNOWN, ColonyPerson.of(null, BORYA, ColonyPerson.UNKNOWN));
    }

    @Test
    void aCampOfAnotherPlayerCountsOnlyWhenThereIsNoHome() {
        assertEquals(OWNER, ColonyPerson.homeOwner(home(OWNER), home(CAMPER)));
        assertEquals(CAMPER, ColonyPerson.homeOwner(null, home(CAMPER)));
        assertEquals(ColonyPerson.UNKNOWN, ColonyPerson.homeOwner(home(null), home(CAMPER)));
    }

    @Test
    void aCampIsHisOwnOnlyFromTheOwnerOfTheMainHome() {
        assertTrue(ColonyPerson.ownCamp(home(OWNER), home(OWNER)));
        assertFalse(ColonyPerson.ownCamp(home(OWNER), home(CAMPER)));
        assertFalse(ColonyPerson.ownCamp(null, home(CAMPER)));
        assertFalse(ColonyPerson.ownCamp(home(null), home(null)));
        assertFalse(ColonyPerson.ownCamp(home(OWNER), null));
    }

    /** Old saves have Borya himself as the giver of the wood and stone he fetches for a craft order. */
    @Test
    void suppliesForACraftOrderAreDoneForItsGiver() {
        assertEquals(GIVER, ColonyPerson.ofSupply(GIVER, BORYA, OWNER));
        assertEquals(GIVER, ColonyPerson.ofSupply(BORYA, BORYA, GIVER));
        assertEquals(GIVER, ColonyPerson.ofSupply(null, BORYA, GIVER));
        assertEquals(OWNER, ColonyPerson.of(ColonyPerson.ofSupply(BORYA, BORYA, null), BORYA, OWNER));
    }
}
