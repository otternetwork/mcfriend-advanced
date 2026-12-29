// По мотивам Borya Plus (https://github.com/andrermakov2013-ctrl/Borya-plus), с разрешения автора.
package net.donila.friend.talk;

import net.donila.friend.mind.Settings;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

/**
 * Реплики между делом: мысли вслух ({@code thought}), разговор ни о чём ({@code ambient}) и шутки ({@code joke}).
 * Говорит их праздный Боря (NothingToDo, и дома тоже) рядом с игроком - тем же путём, что и мысли вслух, одной
 * очередью: после реплики снова ждёт тишины, поэтому болтовни не становится вдвое больше.
 *
 * <p>Выключатель {@link Settings#ambientTalk} (mcfriend.json, на сервере - один на всех игроков): включён - тишина
 * перед репликой 1,5-3 минуты, и из трёх видов выбирается один; выключен - только мысли вслух после 3 минут
 * тишины, как раньше.
 */
public final class AmbientTalk {
    /** Тишина перед репликой, тики: 1,5-3 минуты; выключено - 3 минуты. */
    static final int SILENT_MIN = 1800;
    static final int SILENT_MAX = 3600;
    static final int SILENT_OFF = 3600;
    /** Из пяти реплик: две - мысли вслух, две - разговор, одна - шутка. */
    static final int SHARES = 5;
    static final int THOUGHT_SHARE = 2;
    static final int AMBIENT_SHARE = 2;

    private AmbientTalk() {
    }

    public static boolean enabled() {
        return Settings.get().ambientTalk;
    }

    public static void toggle() {
        Settings settings = Settings.get();
        settings.ambientTalk = !settings.ambientTalk;
        settings.save();
    }

    /** Сколько тишины ждать перед следующей репликой между делом. */
    public static long silence(RandomSource random) {
        return enabled() ? SILENT_MIN + random.nextInt(SILENT_MAX - SILENT_MIN + 1) : SILENT_OFF;
    }

    /** Какую реплику сказать; если в каком-то виде реплик нет, мысль вслух. */
    public static ResourceLocation kind(RandomSource random) {
        if (!enabled()) {
            return Lines.THOUGHT;
        }

        int roll = random.nextInt(SHARES);
        ResourceLocation kind = roll < THOUGHT_SHARE ? Lines.THOUGHT
            : roll < THOUGHT_SHARE + AMBIENT_SHARE ? Lines.AMBIENT
            : Lines.JOKE;
        return Lines.know(kind) ? kind : Lines.THOUGHT;
    }
}
