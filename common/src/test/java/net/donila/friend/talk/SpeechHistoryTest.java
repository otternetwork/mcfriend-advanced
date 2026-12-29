package net.donila.friend.talk;

import static net.donila.friend.SavedTags.assertSame;
import static net.donila.friend.SavedTags.checkStored;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.donila.friend.GameBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.WritableLevelData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

/**
 * Keys of the phrases Borya said: they are saved with him and sent to his window (SpeechHistoryPacket). The speaker and
 * his level are made without their constructors, which need a running server: only the game time is asked of them.
 */
class SpeechHistoryTest {
    private static final long TIME = 1000L;
    private static Unsafe unsafe;

    @BeforeAll
    static void startGame() throws ReflectiveOperationException {
        GameBootstrap.start();
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        unsafe = (Unsafe)unsafeField.get(null);
    }

    private static void set(Class<?> owner, String name, Object target, Object value)
        throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Mob speaker() throws ReflectiveOperationException {
        Object time = Proxy.newProxyInstance(
            WritableLevelData.class.getClassLoader(), new Class<?>[]{WritableLevelData.class},
            (proxy, method, arguments) -> {
                if (method.getName().equals("getGameTime")) {
                    return TIME;
                }

                throw new UnsupportedOperationException(method.toString());
            }
        );
        ServerLevel level = (ServerLevel)unsafe.allocateInstance(ServerLevel.class);
        set(Level.class, "levelData", level, time);
        Mob speaker = (Mob)unsafe.allocateInstance(Zombie.class);
        set(Entity.class, "level", speaker, level);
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
