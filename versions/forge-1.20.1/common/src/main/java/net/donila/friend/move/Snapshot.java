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
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.material.FluidState;

// Снимок не держит живые LevelChunk: путь ищется в другом потоке, а живой кусок в это время меняет и выгружает поток
// сервера (AUDIT 0057). Поэтому на потоке сервера копируются только непустые секции блоков и верх земли.
public final class Snapshot implements BlockGetter {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState UNKNOWN = Blocks.BARRIER.defaultBlockState();
    private final Map<Long, Snapshot.Piece> chunks;
    private final int minY;
    private final int height;
    private final int minSection;
    private final boolean ultraWarm;
    private int unknown;
    private Snapshot.Piece recent;
    private long recentKey = Long.MIN_VALUE;
    // Клетки с голыми проводами Immersive Engineering на момент снимка (ImmersiveWires): путь ищется в другом потоке.
    private final LongSet shockingWires;
    // Куски закрытых для Бори колоний MineColonies на момент снимка (task/Colonies).
    private final LongSet closedColonies;

    private Snapshot(Map<Long, Snapshot.Piece> chunks, int minY, int height, boolean ultraWarm, LongSet shockingWires,
                     LongSet closedColonies) {
        this.chunks = chunks;
        this.minY = minY;
        this.height = height;
        this.minSection = minY >> 4;
        this.ultraWarm = ultraWarm;
        this.shockingWires = shockingWires;
        this.closedColonies = closedColonies;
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

    // Копия секции блоков (null - секции нет или в ней только воздух).
    public PalettedContainer<BlockState> section(int sectionX, int sectionY, int sectionZ) {
        Snapshot.Piece piece = this.chunkAt(sectionX, sectionZ);
        if (piece == null) {
            return null;
        } else {
            int index = sectionY - this.minSection;
            return index >= 0 && index < piece.sections().length ? piece.sections()[index] : null;
        }
    }

    // Только на потоке сервера: читает живые куски и копирует из них то, что нужно поиску в другом потоке.
    public static Snapshot around(Level level, BlockPos centre, int radius) {
        int fromX = centre.getX() - radius >> 4;
        int toX = centre.getX() + radius >> 4;
        int fromZ = centre.getZ() - radius >> 4;
        int toZ = centre.getZ() + radius >> 4;
        Map<Long, Snapshot.Piece> taken = new HashMap<>();

        for (int x = fromX; x <= toX; x++) {
            for (int z = fromZ; z <= toZ; z++) {
                // getChunkNow не ждёт загрузку и не ставит генерацию: снимок берёт только уже готовые куски.
                LevelChunk full = level.getChunkSource().getChunkNow(x, z);
                if (full != null) {
                    taken.put(key(x, z), copy(full));
                }
            }
        }

        return new Snapshot(taken, level.getMinBuildHeight(), level.getHeight(), level.dimensionType().ultraWarm(),
            ImmersiveWires.cells(level), net.donila.friend.task.Colonies.closedChunks(level));
    }

    @SuppressWarnings("unchecked")
    private static Snapshot.Piece copy(LevelChunk full) {
        LevelChunkSection[] live = full.getSections();
        PalettedContainer<BlockState>[] sections = new PalettedContainer[live.length];

        for (int index = 0; index < live.length; index++) {
            LevelChunkSection section = live[index];
            if (section != null && !section.hasOnlyAir()) {
                // copy() годится: копия только читается. Беда из WorldAroundBorya (палитра копии в 1.20.1 зовёт
                // onResize оригинала) бывает лишь при записи в копию.
                sections[index] = section.getStates().copy();
            }
        }

        int[] tops = new int[256];

        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                tops[z << 4 | x] = full.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
            }
        }

        return new Snapshot.Piece(sections, tops);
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
            Snapshot.Piece piece = this.chunkAt(pos.getX() >> 4, pos.getZ() >> 4);
            if (piece == null) {
                this.unknown++;
                return UNKNOWN;
            } else {
                PalettedContainer<BlockState>[] sections = piece.sections();
                int index = (y >> 4) - this.minSection;
                if (index >= 0 && index < sections.length) {
                    PalettedContainer<BlockState> section = sections[index];
                    return section != null ? section.get(pos.getX() & 15, y & 15, pos.getZ() & 15) : AIR;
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
        Snapshot.Piece piece = this.chunkAt(x >> 4, z >> 4);
        return piece == null ? Integer.MIN_VALUE : piece.tops()[(z & 15) << 4 | x & 15];
    }

    private Snapshot.Piece chunkAt(int chunkX, int chunkZ) {
        long want = key(chunkX, chunkZ);
        if (want == this.recentKey) {
            return this.recent;
        }

        Snapshot.Piece found = this.chunks.get(want);
        this.recentKey = want;
        this.recent = found;
        return found;
    }

    // Копия одного куска: секции по индексу как в LevelChunk.getSections() (null - пусто), tops[z << 4 | x] - верх
    // MOTION_BLOCKING_NO_LEAVES + 1, как раньше давал chunk.getHeight.
    private record Piece(PalettedContainer<BlockState>[] sections, int[] tops) {
    }
}
