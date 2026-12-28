package net.donila.friend.move;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.material.FluidState;

public final class Snapshot implements BlockGetter {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState UNKNOWN = Blocks.BARRIER.defaultBlockState();
    private final Map<Long, LevelChunk> chunks;
    private final int minY;
    private final int height;
    private final boolean ultraWarm;
    private int unknown;
    private LevelChunk recent;
    private long recentKey = Long.MIN_VALUE;
    // Клетки с голыми проводами Immersive Engineering на момент снимка (ImmersiveWires): путь ищется в другом потоке.
    private final LongSet shockingWires;
    // Куски закрытых для Бори колоний MineColonies на момент снимка (task/Colonies).
    private final LongSet closedColonies;

    // Ловушки модов с настройками на момент снимка (TrapZones).
    private final TrapZones.Zones trapZones;

    private Snapshot(Map<Long, LevelChunk> chunks, int minY, int height, boolean ultraWarm, LongSet shockingWires,
                     LongSet closedColonies, TrapZones.Zones trapZones) {
        this.chunks = chunks;
        this.minY = minY;
        this.height = height;
        this.ultraWarm = ultraWarm;
        this.shockingWires = shockingWires;
        this.closedColonies = closedColonies;
        this.trapZones = trapZones;
    }

    public boolean ultraWarm() {
        return this.ultraWarm;
    }

    public LongSet shockingWires() {
        return this.shockingWires;
    }

    public LongSet closedColonies() {
        return this.closedColonies;
    }

    TrapZones.Zones trapZones() {
        return this.trapZones;
    }

    public LevelChunkSection section(int sectionX, int sectionY, int sectionZ) {
        LevelChunk chunk = this.chunkAt(sectionX, sectionZ);
        if (chunk == null) {
            return null;
        } else {
            LevelChunkSection[] sections = chunk.getSections();
            int index = chunk.getSectionIndexFromSectionY(sectionY);
            if (index >= 0 && index < sections.length) {
                LevelChunkSection section = sections[index];
                return section != null && !section.hasOnlyAir() ? section : null;
            } else {
                return null;
            }
        }
    }

    // Снимок держит живые LevelChunk, и поиск пути читает их в своём потоке - это известно (AUDIT 0057). Копия на
    // потоке сервера (радиус 160 - ~441 кусок, тысячи секций на каждый поиск) - только после замеров и своей схемы:
    // копировать секцию при первом касании или брать меньший радиус.
    public static Snapshot around(Level level, BlockPos centre, int radius) {
        int fromX = centre.getX() - radius >> 4;
        int toX = centre.getX() + radius >> 4;
        int fromZ = centre.getZ() - radius >> 4;
        int toZ = centre.getZ() + radius >> 4;
        Map<Long, LevelChunk> taken = new HashMap<>();

        for (int x = fromX; x <= toX; x++) {
            for (int z = fromZ; z <= toZ; z++) {
                // getChunkNow не ждёт загрузку и не ставит генерацию: снимок берёт только уже готовые куски.
                LevelChunk full = level.getChunkSource().getChunkNow(x, z);
                if (full != null) {
                    taken.put(key(x, z), full);
                }
            }
        }

        return new Snapshot(taken, level.getMinBuildHeight(), level.getHeight(), level.dimensionType().ultraWarm(),
            ImmersiveWires.cells(level), net.donila.friend.task.Colonies.closedChunks(level),
            TrapZones.of(level));
    }

    public int unknown() {
        return this.unknown;
    }

    public int size() {
        return this.chunks.size();
    }

    private static long key(int chunkX, int chunkZ) {
        return (long)chunkX << 32 ^ chunkZ & 4294967295L;
    }

    public BlockState getBlockState(BlockPos pos) {
        int y = pos.getY();
        if (y >= this.minY && y < this.minY + this.height) {
            LevelChunk chunk = this.chunkAt(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) {
                this.unknown++;
                return UNKNOWN;
            } else {
                LevelChunkSection[] sections = chunk.getSections();
                int index = chunk.getSectionIndex(y);
                if (index >= 0 && index < sections.length) {
                    LevelChunkSection section = sections[index];
                    return section != null && !section.hasOnlyAir() ? section.getBlockState(pos.getX() & 15, y & 15, pos.getZ() & 15) : AIR;
                } else {
                    return AIR;
                }
            }
        } else {
            return AIR;
        }
    }

    public FluidState getFluidState(BlockPos pos) {
        return this.getBlockState(pos).getFluidState();
    }

    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    public int getMinBuildHeight() {
        return this.minY;
    }

    public int getHeight() {
        return this.height;
    }

    public int top(int x, int z) {
        LevelChunk chunk = this.chunkAt(x >> 4, z >> 4);
        return chunk == null ? Integer.MIN_VALUE : chunk.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
    }

    private LevelChunk chunkAt(int chunkX, int chunkZ) {
        long want = key(chunkX, chunkZ);
        if (want == this.recentKey) {
            return this.recent;
        }

        LevelChunk found = this.chunks.get(want);
        this.recentKey = want;
        this.recent = found;
        return found;
    }
}
