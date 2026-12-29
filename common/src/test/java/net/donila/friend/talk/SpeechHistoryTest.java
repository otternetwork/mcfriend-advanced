package net.donila.friend.talk;

import static net.donila.friend.SavedTags.assertSame;
import static net.donila.friend.SavedTags.checkStored;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.donila.friend.GameBootstrap;
import net.donila.friend.WithoutConstructor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Keys of the phrases Borya said: they are saved with him and sent to his window (SpeechHistoryPacket). The speaker and
 * his level are made without their constructors, which need a running server: only the game time is asked of them.
 */
class SpeechHistoryTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static Mob speaker() throws ReflectiveOperationException {
        Mob speaker = WithoutConstructor.make(Zombie.class);
        WithoutConstructor.set(Entity.class, "level", speaker, WithoutConstructor.level(1000L));
        return speaker;
    }

    private static void remember(Bubble bubble, Lines.Phrase phrase) throws ReflectiveOperationException {
        Method remember = Bubble.class.getDeclaredMethod("remember", Lines.Phrase.class);
        remember.setAccessible(true);
        remember.invoke(bubble, phrase);
    }

    private static CompoundTag history(String key, Bubble bubble) {
        CompoundTag history = new CompoundTag();
        history.put(key, bubble.historySnapshot());
        return history;
    }

    @Test
    void saidPhrases() throws IOException, ReflectiveOperationException {
        Bubble bubble = new Bubble(speaker(), null);
        Lines.Piece hello = new Lines.Piece("Привет.", 1, "радость", 2, false, Map.of("en", "Hello.", "de", "Hallo."));
        Lines.Piece howAreYou = new Lines.Piece("Как ты?", 3, "вопрос", 4, true, Map.of("en", "How are you?"));
        remember(bubble, new Lines.Phrase(List.of(hello, howAreYou), 5, "радость", Set.of("тебе")));
        remember(bubble, new Lines.Phrase(List.of(new Lines.Piece("Дождь.", 6, "спокойно")), 7, "спокойно"));
        // The packet names the list "entries" (BoryaWindowServer.opens2), the save "SpeechHistory" (BoryaEntity).
        checkStored("speech_history", history("SpeechHistory", bubble));

        Bubble loaded = new Bubble(speaker(), null);
        loaded.readHistory(history("SpeechHistory", bubble));
        assertSame(history("SpeechHistory", bubble), history("SpeechHistory", loaded));
    }
}
