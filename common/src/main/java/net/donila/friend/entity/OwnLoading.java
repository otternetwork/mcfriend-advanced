package net.donila.friend.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import net.donila.friend.platform.Platform;
import net.donila.friend.McFriend;
import net.donila.friend.mind.Settings;

import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

public final class OwnLoading extends SavedData {
    private static final String NAME = "mcfriend_own_loading";
    public static final Factory<OwnLoading> FACTORY = new Factory<>(OwnLoading::new, OwnLoading::load, null);
    // Ключ билета - UUID Бори, а не кусок (AUDIT 0060): у двух Борь в одном куске с одним радиусом билеты были равны, и
    // уход одного снимал прогрузку второго. Билеты-области не сохраняются в мир, смена ключа старым сохранениям не мешает.
    public static final TicketType<UUID> TICKET = TicketType.create("mcfriend_borya", UUID::compareTo);
    private static final int WAKE = 1200;
    public static final TicketType<ChunkPos> ALARM = TicketType.create("mcfriend_borya_wake", Comparator.comparingLong(ChunkPos::toLong), 1200);
    private static final List<Expected> EXPECTED = new ArrayList<>();
    private final Map<UUID, Long> where = new HashMap<>();

    public static OwnLoading of(ServerLevel level) {
        return (OwnLoading)level.getDataStorage().computeIfAbsent(FACTORY, "mcfriend_own_loading");
    }

    boolean hasSavedCompanion() {
        return !this.where.isEmpty();
    }

    /** Боря и кусок, где он был последним, для проверки «есть ли он где-то» ({@link BringBack}). */
    Map<UUID, Long> saved() {
        return Map.copyOf(this.where);
    }

    /** Снять запись о Боре, которого в его куске уже нет: кусок загружен, а Бори там не нашли. */
    void forget(UUID borya) {
        if (this.where.remove(borya) != null) {
            this.setDirty();
        }
    }

    public static void register() {
        Platform.get().events().serverStarted(OwnLoading::wokeHim);
        Platform.get().events().entityUnload(OwnLoading::leavesLevel);
        Platform.get().events().serverTickEnd(OwnLoading::holdExpected);
    }

    private static void wokeHim(MinecraftServer server) {
        int radius = Settings.get().ownLoading();
        // Мир могли сменить без перезапуска игры: ждать тех, кто остался в прежнем, незачем.
        EXPECTED.clear();

        for (ServerLevel level : server.getAllLevels()) {
            for (Entry<UUID, Long> e : of(level).where.entrySet()) {
                ChunkPos piece3 = new ChunkPos(e.getValue());
                level.getChunkSource().addRegionTicket(ALARM, piece3, radius, piece3);
                EXPECTED.add(new Expected(level, e.getKey(), server.getTickCount() + WAKE));
                McFriend.LOGGER.info("Своя прогрузка: бужу место Бори {} в {}, кусок {}", new Object[]{e.getKey(), level.dimension().location(), piece3});
            }
        }
    }

    static void hold(BoryaEntity borya) {
        if (borya.isRemoved()) {
            // Копия уже в другом мире: эта больше ничего не держит.
            return;
        }

        ServerLevel level = (ServerLevel)borya.level();
        ChunkPos here = borya.chunkPosition();
        int radius = Settings.get().ownLoading();
        if (!here.equals(borya.ticketWhere) || radius != borya.ticketRadius) {
            ServerChunkCache piece2 = level.getChunkSource();
            piece2.addRegionTicket(TICKET, here, radius, borya.getUUID());
            if (borya.ticketWhere != null) {
                piece2.removeRegionTicket(TICKET, borya.ticketWhere, borya.ticketRadius, borya.getUUID());
            }

            borya.ticketWhere = here;
            borya.ticketRadius = radius;
            OwnLoading data = of(level);
            data.where.put(borya.getUUID(), here.toLong());
            data.setDirty();
            // Он один и сейчас здесь: запись о нём в другом мире (из старых сохранений) неверна и зря будила бы то место.
            for (ServerLevel other : level.getServer().getAllLevels()) {
                if (other != level) {
                    of(other).forget(borya.getUUID());
                }
            }
        }
    }

    /** Копия, что вернул перенос в другой мир: держит своё место сразу, а не со своего первого тика. null - не перенёсся. */
    static void holdMoved(Entity moved) {
        // В незагруженном куске тика не будет, и без этого он пропал бы там, пока рядом не пройдёт игрок.
        if (moved instanceof BoryaEntity borya && borya.level() instanceof ServerLevel) {
            hold(borya);
        }
    }

    /**
     * То же для переноса, который копию не возвращает (/tp): будит место прибытия, а свой билет он возьмёт с первого
     * тика. Запись о месте нужна и до него: по ней его ищут после перезапуска и не зовут второго ({@link BringBack}).
     */
    static void arrives(ServerLevel level, UUID borya, ChunkPos where) {
        OwnLoading data = of(level);
        data.where.put(borya, where.toLong());
        data.setDirty();
        level.getChunkSource().addRegionTicket(ALARM, where, Settings.get().ownLoading(), where);
        EXPECTED.add(new Expected(level, borya, level.getServer().getTickCount() + WAKE));
    }

    /**
     * Кого разбудили - держит своё место, как только появился, а не со своего первого тика: в мире без игроков
     * сущности через 300 тиков не тикают (emptyTime в ServerLevel), и билет-будильник кончился бы раньше.
     */
    private static void holdExpected(MinecraftServer server) {
        if (!EXPECTED.isEmpty()) {
            EXPECTED.removeIf(expected -> {
                if (expected.level().getEntity(expected.borya()) instanceof BoryaEntity borya && !borya.isRemoved()) {
                    hold(borya);
                    return true;
                }

                return server.getTickCount() > expected.until();
            });
        }
    }

    /** Боря, чьё место разбудили билетом {@link #ALARM}, и тик сервера, до которого его ждать. */
    private record Expected(ServerLevel level, UUID borya, int until) {
    }

    // Переход в другой мир (портал, /tp) убирает прежнюю копию через setRemoved, мимо BoryaEntity.remove: билет, запись
    // и поиск пути снимаем здесь, иначе то место осталось бы загруженным до перезапуска.
    private static void leavesLevel(Entity entity, ServerLevel level) {
        if (entity instanceof BoryaEntity borya && borya.getRemovalReason() == RemovalReason.CHANGED_DIMENSION) {
            release2(borya, RemovalReason.CHANGED_DIMENSION);
            borya.cancelRouteSearch();
        }
    }

    static void release2(BoryaEntity borya, RemovalReason whySo) {
        ServerLevel level = (ServerLevel)borya.level();
        if (borya.ticketWhere != null) {
            level.getChunkSource().removeRegionTicket(TICKET, borya.ticketWhere, borya.ticketRadius, borya.getUUID());
            borya.ticketWhere = null;
        }

        if (whySo != RemovalReason.UNLOADED_TO_CHUNK && whySo != RemovalReason.UNLOADED_WITH_PLAYER) {
            OwnLoading data = of(level);
            if (data.where.remove(borya.getUUID()) != null) {
                data.setDirty();
            }
        }
    }

    public CompoundTag save(CompoundTag nbt, Provider registryLookup) {
        CompoundTag all = new CompoundTag();

        for (Entry<UUID, Long> e : this.where.entrySet()) {
            all.putLong(e.getKey().toString(), e.getValue());
        }

        nbt.put("borya", all);
        return nbt;
    }

    public static OwnLoading load(CompoundTag tag, Provider registries) {
        OwnLoading data = new OwnLoading();
        CompoundTag all = tag.getCompound("borya");

        for (String key : all.getAllKeys()) {
            try {
                data.where.put(UUID.fromString(key), all.getLong(key));
            } catch (IllegalArgumentException var7) {
            }
        }

        return data;
    }
}
