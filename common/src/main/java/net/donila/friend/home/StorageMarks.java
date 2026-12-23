package net.donila.friend.home;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.donila.friend.box.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.saveddata.SavedData;

// Хранилища, которые игроки отметили как Борины (колесо, глядя на сундук). Это подсказка, а не запрет: своё Боря
// кладёт сначала сюда, а когда тут полно - в другие хранилища дома; еду тоже берёт сначала отсюда. Отметка не чья-то:
// Боря один на всех, снять её может любой игрок. Двойной сундук отмечается обеими половинами, и тогда, когда к
// отмеченному сундуку приставили второй (joinHalves).
// Хранится по миру (измерению) в mcfriend_storage_marks; блок сломали или заменили не хранилищем - отметка
// снимается, когда кусок загружен (StoragePawSync).
public final class StorageMarks extends SavedData {
    private static final String NAME = "mcfriend_storage_marks";
    private static final String MARKS = "marks";
    // Столько отметок в мире хватит любому дому; больше не принимаем, чтобы файл и пакет не росли без меры.
    static final int MOST = 512;
    private static final SavedData.Factory<StorageMarks> FACTORY =
        new SavedData.Factory<>(StorageMarks::new, StorageMarks::load, null);
    private final LongOpenHashSet marks = new LongOpenHashSet();

    public static StorageMarks of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    // Отмечено ли хранилище на этом месте (у двойного сундука - любая из половин).
    public static boolean marked(ServerLevel level, BlockPos where) {
        StorageMarks data = of(level);
        if (data.marks.isEmpty()) {
            return false;
        } else if (data.marks.contains(where.asLong())) {
            return true;
        }

        BlockPos other = otherHalf(level, where);
        return other != null && data.marks.contains(other.asLong());
    }

    // Есть ли в этом доме хоть одно Борино хранилище. Нет - все хранилища дома для него одинаково свои, как раньше.
    public static boolean anyIn(ServerLevel level, HomeMemory.Home home) {
        if (home == null) {
            return false;
        }

        for (long packed : of(level).marks) {
            if (BoryaBed.inHome(home, BlockPos.of(packed))) {
                return true;
            }
        }

        return false;
    }

    // Отметить или снять; false - ничего не изменилось (уже так или отметок слишком много).
    public static boolean set(ServerLevel level, BlockPos where, boolean mark) {
        StorageMarks data = of(level);
        BlockPos other = otherHalf(level, where);
        boolean changed;
        if (mark) {
            if (data.marks.size() >= MOST) {
                return false;
            }

            changed = data.marks.add(where.asLong());
            if (other != null) {
                changed |= data.marks.add(other.asLong());
            }
        } else {
            changed = data.marks.remove(where.asLong());
            if (other != null) {
                changed |= data.marks.remove(other.asLong());
            }
        }

        if (changed) {
            data.setDirty();
        }

        return changed;
    }

    long[] all() {
        return this.marks.toLongArray();
    }

    // Блок на этом месте сменился (сломали, заменили, взорвали): отметка была у старого хранилища, новое на том же
    // месте - не Борино. Зовётся из mixin ChunkBlockChange сразу, а не ждёт секундной проверки forgetGone: иначе
    // сундук, поставленный на место сломанного за секунду, оставался с лапкой.
    public static void blockChanged(ServerLevel level, BlockPos where) {
        StorageMarks data = of(level);
        if (!data.marks.isEmpty() && data.marks.remove(where.asLong())) {
            data.setDirty();
        }
    }

    // Снять отметки там, где хранилища больше нет. Только в загруженных кусках: незагруженный не грузим.
    void forgetGone(ServerLevel level) {
        LongArrayList gone = new LongArrayList();
        for (long packed : this.marks) {
            BlockPos where = BlockPos.of(packed);
            if (level.isLoaded(where) && !Storage.looks(level, where, level.getBlockState(where))) {
                gone.add(packed);
            }
        }

        if (!gone.isEmpty()) {
            this.marks.removeAll(gone);
            this.setDirty();
        }
    }

    // Отмеченный одинарный сундук стал половиной двойного (рядом поставили сундук): отмечаю и вторую половину, как
    // set делает с двойным. Иначе в файле оставалась одна половина: marked считал Бориным весь двойной сундук, а лапка
    // (она рисуется на левой половине) пропадала, если отмечена была правая. Только в загруженных кусках.
    void joinHalves(ServerLevel level) {
        LongArrayList joined = new LongArrayList();
        for (long packed : this.marks) {
            BlockPos where = BlockPos.of(packed);
            BlockPos other = otherHalf(level, where);
            if (other != null && !this.marks.contains(other.asLong()) && where.equals(otherHalf(level, other))) {
                joined.add(other.asLong());
            }
        }

        boolean changed = false;
        for (long packed : joined) {
            if (this.marks.size() < MOST) {
                changed |= this.marks.add(packed);
            }
        }

        if (changed) {
            this.setDirty();
        }
    }

    // Вторая половина двойного сундука или null.
    public static BlockPos otherHalf(ServerLevel level, BlockPos where) {
        if (!level.isLoaded(where)) {
            return null;
        }

        BlockState state = level.getBlockState(where);
        if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
            && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            return where.relative(ChestBlock.getConnectedDirection(state));
        } else {
            return null;
        }
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider registries) {
        nbt.put(MARKS, new LongArrayTag(this.marks.toLongArray()));
        return nbt;
    }

    public static StorageMarks load(CompoundTag tag, HolderLookup.Provider registries) {
        StorageMarks data = new StorageMarks();
        for (long packed : tag.getLongArray(MARKS)) {
            if (data.marks.size() < MOST) {
                data.marks.add(packed);
            }
        }

        return data;
    }
}
