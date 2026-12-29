package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class ThingMemoryTest {
    private static final String FRIDGE = "thing_fridge";
    private static final String GLOBE = "thing_globe";

    @Test
    void isSurprisedOnce() {
        ThingMemory memory = new ThingMemory();
        assertNull(memory.notice(List.of(), true));
        assertEquals(FRIDGE, memory.notice(List.of(FRIDGE), true));
        assertNull(memory.notice(List.of(FRIDGE), true));
        assertEquals(GLOBE, memory.notice(List.of(FRIDGE, GLOBE), true));
    }

    @Test
    void whatHeSeesWhileBusyIsNoSurpriseLater() {
        ThingMemory memory = new ThingMemory();
        assertNull(memory.notice(List.of(FRIDGE), false));
        assertTrue(memory.knows(FRIDGE));
        assertNull(memory.notice(List.of(FRIDGE), true));
    }

    @Test
    void ofSeveralNewThingsOnlyTheNearestSurprises() {
        ThingMemory memory = new ThingMemory();
        assertEquals(GLOBE, memory.notice(List.of(GLOBE, FRIDGE), true));
        assertNull(memory.notice(List.of(GLOBE, FRIDGE), true));
    }

    @Test
    void talksOfAKindOncePerDayAndNotTwiceInARow() {
        ThingMemory memory = new ThingMemory();
        List<String> both = List.of("thing_fridge", "thing_globe");
        assertEquals(List.of(), memory.topics(both, 0L));
        memory.notice(List.of(FRIDGE, GLOBE), false);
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
        memory.notice(List.of(FRIDGE, GLOBE), false);
        memory.said("thing_globe", 500L);
        CompoundTag saved = new CompoundTag();
        memory.save(saved);

        ThingMemory loaded = new ThingMemory();
        loaded.load(saved, 600L);
        assertNull(loaded.notice(List.of(FRIDGE), true));
        assertEquals(List.of("thing_fridge"), loaded.topics(List.of("thing_fridge", "thing_globe"), 700L));

        loaded.load(new CompoundTag(), 600L);
        assertFalse(loaded.knowsAnything());
    }

    @Test
    void tellsAboutTheColonyOncePerVisit() {
        ColonyVisit visit = new ColonyVisit();
        visit.inside(5000L, null);
        assertFalse(visit.shouldTell(5000L, false));
        visit.dropped(5000L);
        // Другая фраза ещё висит: ждёт её конца, но не вечно.
        assertTrue(visit.shouldTell(5000L + ColonyVisit.WAITS - 1L, false));
        assertFalse(visit.shouldTell(5000L + ColonyVisit.WAITS, false));
        visit.tell();
        visit.inside(5001L, null);
        visit.dropped(5001L);
        assertFalse(visit.shouldTell(5001L, false));
        visit.inside(5001L + ColonyVisit.LEFT, null);
        visit.dropped(5001L + ColonyVisit.LEFT);
        assertTrue(visit.shouldTell(5001L + ColonyVisit.LEFT, false));
    }

    @Test
    void tellsAboutTheColonyAgainForANewOrder() {
        ColonyVisit visit = new ColonyVisit();
        UUID giver = new UUID(1L, 2L);
        visit.inside(5000L, giver);
        assertTrue(visit.shouldTell(5000L, true));
        visit.tell();
        visit.inside(5010L, giver);
        assertFalse(visit.shouldTell(5010L, true));
        visit.inside(5020L, null);
        visit.inside(5030L, giver);
        assertTrue(visit.shouldTell(5030L, true));
        visit.tell();
        // Прежний заказ сменился заказом другого игрока без перерыва.
        visit.inside(5040L, new UUID(3L, 4L));
        assertTrue(visit.shouldTell(5040L, true));
        visit.tell();
        visit.inside(5050L, new UUID(3L, 4L));
        assertFalse(visit.shouldTell(5050L, true));
    }
}
