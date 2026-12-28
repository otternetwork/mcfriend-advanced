package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.donila.friend.GameBootstrap;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Met;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class FriendsAndFoesTest {
    /** Stands in for a creature of the mod. */
    public static class Creature {
        public boolean isGrumpy() {
            return true;
        }

        public Object getDarkSpotPos() {
            throw new IllegalStateException("another version of the mod");
        }
    }

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static OptionalMethod method(boolean modLoaded, String className, String methodName) {
        return new OptionalMethod(() -> modLoaded, className, methodName);
    }

    @Test
    void callsTheMethodOfTheMod() {
        OptionalMethod grumpy = method(true, Creature.class.getName(), "isGrumpy");
        assertEquals(true, grumpy.call(new Creature()));
        assertNull(grumpy.call("not a creature"));
        assertEquals(true, grumpy.call(new Creature()));
    }

    @Test
    void doesWithoutAMissingModClassOrMethod() {
        assertNull(method(false, Creature.class.getName(), "isGrumpy").call(new Creature()));
        assertNull(method(true, "com.example.NoSuchEntity", "isGrumpy").call(new Creature()));
        assertNull(method(true, Creature.class.getName(), "noSuchMethod").call(new Creature()));
    }

    @Test
    void looksTheMethodUpOnce() {
        AtomicInteger lookups = new AtomicInteger();
        OptionalMethod missing = new OptionalMethod(
            () -> lookups.incrementAndGet() > 0, "com.example.NoSuchEntity", "isGrumpy");
        missing.call(new Creature());
        missing.call(new Creature());
        assertEquals(1, lookups.get());
    }

    @Test
    void aFailingMethodGivesNothing() {
        OptionalMethod darkSpot = method(true, Creature.class.getName(), "getDarkSpotPos");
        assertNull(darkSpot.call(new Creature()));
        assertNull(darkSpot.call(new Creature()));
    }

    @Test
    void everyCreatureHasALineOfItsOwn() {
        Lines.load();
        for (String mark : FriendsAndFoes.MEETS.values()) {
            Lines.Phrase phrase = Lines.aboutIt(Lines.FAF_MEET, null, new Met(), RandomSource.create(1L),
                Set.of(mark), Set.of(mark));
            assertFalse(phrase.empty(), mark);
        }

        assertFalse(Lines.aboutIt(Lines.FAF_GLARE_TORCH, null, new Met(), RandomSource.create(1L)).empty());
        assertFalse(Lines.aboutIt(Lines.FIGHT_ILLUSION, null, new Met(), RandomSource.create(1L)).empty());
    }
}
