package net.donila.friend.task;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;

/**
 * Сколько раз Боря спрашивал о тёмном угле, на который ворчит остроликий: не чаще раза в {@link #PAUSE} тиков, не
 * больше {@link #PER_DAY} раз за игровой день и об одном угле раз в день. Не сохраняется: после перезапуска
 * остроликий найдёт угол заново.
 */
final class GlareQuestions {
    static final long PAUSE = 2400L;
    static final int PER_DAY = 3;
    /** Остроликий каждый раз берёт случайную тёмную клетку: клетки ближе этого - тот же угол, их осветит один факел. */
    static final double SAME_CORNER = 4.0;
    private final List<BlockPos> askedToday = new ArrayList<>();
    private long day = Long.MIN_VALUE;
    private long nextAt = Long.MIN_VALUE;

    boolean may(long gameTime, long today, BlockPos spot) {
        if (gameTime < this.nextAt) {
            return false;
        }

        return today != this.day
            || this.askedToday.size() < PER_DAY
                && this.askedToday.stream().noneMatch(asked -> asked.closerThan(spot, SAME_CORNER));
    }

    void asked(long gameTime, long today, BlockPos spot) {
        if (today != this.day) {
            this.day = today;
            this.askedToday.clear();
        }

        this.askedToday.add(spot.immutable());
        this.nextAt = gameTime + PAUSE;
    }
}
