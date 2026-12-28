package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.donila.friend.task.ThingMemory.Sighting;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class ThingMemoryTest {
    private static final Sighting FRIDGE = new Sighting("thing_fridge", true);
    private static final Sighting GLOBE = new Sighting("thing_globe", true);
    private static final Sighting HIDDEN_ALTAR = new Sighting("thing_blood_altar", false);

    @Test
    void isSurprisedOnce() {
        ThingMemory memory = new ThingMemory();
        assertEquals("thing_fridge", memory.notice(List.of(FRIDGE), true));
        assertNull(memory.notice(List.of(FRIDGE), true));
    }

    @Test
    void whatHeMeetsWhileBusyIsNoSurpriseLater() {
        ThingMemory memory = new ThingMemory();
        assertNull(memory.notice(List.of(FRIDGE, HIDDEN_ALTAR), false));
        assertTrue(memory.knows("thing_fridge"));
        assertTrue(memory.knows("thing_blood_altar"));
        assertNull(memory.notice(List.of(FRIDGE), true));
    }

    @Test
    void ofSeveralNewThingsOnlyTheNearestSurprises() {
        ThingMemory memory = new ThingMemory();
        assertEquals("thing_globe", memory.notice(List.of(HIDDEN_ALTAR, GLOBE, FRIDGE), true));
        assertNull(memory.notice(List.of(new Sighting("thing_blood_altar", true), GLOBE, FRIDGE), true));
    }

    @Test
    void whatHeCannotSeeStaysNew() {
        ThingMemory memory = new ThingMemory();
        assertNull(memory.notice(List.of(HIDDEN_ALTAR), true));
        assertFalse(memory.knows("thing_blood_altar"));
        assertEquals("thing_blood_altar", memory.notice(List.of(new Sighting("thing_blood_altar", true)), true));
    }

    @Test
    void whatPlayersHaveUsedForAWhileIsNoSurpriseEvenUnseen() {
        ThingMemory memory = new ThingMemory();
        memory.standing(List.of("thing_fridge"), 100L);
        memory.standing(List.of("thing_fridge"), 100L + ThingMemory.STOOD - 1);
        assertFalse(memory.knows("thing_fridge"));
        memory.standing(List.of("thing_fridge"), 100L + ThingMemory.STOOD);
        assertNull(memory.notice(List.of(FRIDGE), true));
        assertEquals("thing_globe", memory.notice(List.of(FRIDGE, GLOBE), true));
    }

    @Test
    void whatStoodThereBeforeIsNoSurprise() {
        ThingMemory memory = new ThingMemory();
        memory.learn(List.of("thing_fridge"));
        assertNull(memory.notice(List.of(FRIDGE), true));
        assertEquals(List.of("thing_fridge"), memory.topics(List.of("thing_fridge"), 0L));
    }

    @Test
    void talksOfAKindOncePerDayAndNotTwiceInARow() {
        ThingMemory memory = new ThingMemory();
        List<String> both = List.of("thing_fridge", "thing_globe");
        assertEquals(List.of(), memory.topics(both, 0L));
        memory.learn(both);
        memory.said("thing_fridge", 100L);
        assertEquals(List.of("thing_globe"), memory.topics(both, 200L));
        assertEquals(List.of("thing_globe"), memory.topics(both, 100L + ThingMemory.DAY));
        memory.saidOther();
        assertEquals(List.of("thing_globe"), memory.topics(both, 99L + ThingMemory.DAY));
        assertEquals(both, memory.topics(both, 100L + ThingMemory.DAY));
    }

    @Test
    void remembersAfterARestart() {
        ThingMemory memory = new ThingMemory();
        memory.learn(List.of("thing_fridge", "thing_globe"));
        memory.settle();
        memory.said("thing_globe", 500L);
        CompoundTag saved = new CompoundTag();
        memory.save(saved);

        ThingMemory loaded = new ThingMemory();
        loaded.load(saved, 600L);
        assertTrue(loaded.settled());
        assertNull(loaded.notice(List.of(FRIDGE), true));
        assertEquals(List.of("thing_fridge"), loaded.topics(List.of("thing_fridge", "thing_globe"), 700L));

        loaded.load(new CompoundTag(), 600L);
        assertFalse(loaded.settled());
        assertFalse(loaded.knowsAnything());
    }

    @Test
    void tellsAboutTheColonyOncePerVisit() {
        ColonyVisit visit = new ColonyVisit();
        visit.inside(5000L);
        assertFalse(visit.told());
        visit.tell();
        visit.inside(5001L);
        visit.inside(5001L + ColonyVisit.LEFT - 1L);
        assertTrue(visit.told());
        visit.inside(5000L + 2L * ColonyVisit.LEFT);
        assertFalse(visit.told());
    }
}
