package net.donila.friend.task;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import net.minecraft.world.level.ChunkPos;

/** Счёт закрытых кусков для {@link Colonies}, без мира и без MineColonies. */
final class ClosedChunks {
    private ClosedChunks() {
    }

    /** Те из closed, что не дальше radius кусков от центра. */
    static LongOpenHashSet around(LongSet closed, int centreX, int centreZ, int radius) {
        LongOpenHashSet near = new LongOpenHashSet();
        for (long key : closed) {
            if (Math.abs(ChunkPos.getX(key) - centreX) <= radius && Math.abs(ChunkPos.getZ(key) - centreZ) <= radius) {
                near.add(key);
            }
        }
        return near;
    }

    /** Ответ одного Бори о куске: в его набор own - как есть, в набор мира - закрыт, если закрыт ему или другому. */
    static void judge(long key, boolean shut, LongSet own, LongSet closed, List<LongSet> others) {
        if (shut) {
            own.add(key);
        }
        if (shut || others.stream().anyMatch(other -> other.contains(key))) {
            closed.add(key);
        } else {
            closed.remove(key);
        }
    }
}
