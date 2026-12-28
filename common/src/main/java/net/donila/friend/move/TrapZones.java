package net.donila.friend.move;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.lang.reflect.InvocationTargetException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.SecurityCraftProtection;
import net.donila.friend.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityTypeTest;

// Ловушки модов, про которые мало знать блок: нужны настройки его блок-сущности. SecurityCraft: мина, прыгающая мина и
// клеймор срабатывают от любого моба, но обезвреженные (свойство блока deactivated) и настроенные только на игроков -
// нет, их Боря не обходит. Клеймор бьёт не под собой, а по клеткам перед собой - они тоже ловушка.
// Путь ищется в другом потоке по Snapshot, где блок-сущностей нет, поэтому раз в REFRESH тиков на потоке сервера
// просматриваются блок-сущности кусков вокруг каждого Бори, а поиск пути читает готовое (как ImmersiveWires).
public final class TrapZones {
    private static final int REFRESH = 100;
    /** Кусков в каждую сторону: столько же берёт снимок для поиска пути (160 блоков). */
    private static final int CHUNKS = 10;
    /** Дальность клеймора, если мод её не отдал: его значение по умолчанию. */
    private static final int CLAYMORE_RANGE = 5;
    private static final Zones NONE = new Zones(0L, LongSets.EMPTY_SET, LongSets.EMPTY_SET);
    private static final Map<ResourceKey<Level>, Zones> ZONES = new ConcurrentHashMap<>();
    private static final Set<String> BROKEN = ConcurrentHashMap.newKeySet();
    private static boolean securityCraft;

    private TrapZones() {
    }

    public static void register() {
        ZONES.clear();
        BROKEN.clear();
        securityCraft = Platform.get().isModLoaded("securitycraft");
        Platform.get().events().serverStarted(server -> ZONES.clear());
    }

    /** Мина, которая сработает от Бори, или клетка перед клеймором. */
    public static boolean trap(BlockGetter level, BlockPos pos, BlockState state) {
        if (!securityCraft) {
            return false;
        }

        Zones zones = zones(level);
        if (!zones.claymoreFront().isEmpty() && zones.claymoreFront().contains(pos.asLong())) {
            return true;
        }
        return mine(zones, pos, state);
    }

    /** Только сама мина, которая сработает от Бори: на неё он и не встаёт. */
    static boolean mine(BlockGetter level, BlockPos pos, BlockState state) {
        return securityCraft && mine(zones(level), pos, state);
    }

    private static boolean mine(Zones zones, BlockPos pos, BlockState state) {
        return SecurityCraftProtection.mine(state.getBlock()) && armed(state)
            && !zones.harmlessMines().contains(pos.asLong());
    }

    /** Мина не обезврежена кусачками. */
    static boolean armed(BlockState state) {
        Property<?> deactivated = state.getBlock().getStateDefinition().getProperty("deactivated");
        return !(deactivated instanceof BooleanProperty off) || !state.getValue(off);
    }

    /** Клетки, по которым бьёт клеймор: его дальность считается вместе с его собственной клеткой. */
    static LongSet claymoreFront(BlockPos claymore, Direction facing, int range) {
        LongOpenHashSet front = new LongOpenHashSet();
        for (int step = 1; step < range; step++) {
            front.add(claymore.relative(facing, step).asLong());
        }
        return front;
    }

    /** level - мир сервера, снимок для поиска пути или вид поверх них; иначе ловушек с настройками не видно. */
    private static Zones zones(BlockGetter level) {
        BlockGetter world = level;
        while (world instanceof Carved carved) {
            world = carved.under();
        }
        return world instanceof Snapshot snapshot ? snapshot.trapZones()
            : world instanceof ServerLevel server ? of(server) : NONE;
    }

    /** Ловушки этого мира. Пересчитывает только на потоке сервера, другим потокам - последнее. */
    static Zones of(Level level) {
        if (!securityCraft || !(level instanceof ServerLevel server)) {
            return NONE;
        }

        Zones known = ZONES.get(server.dimension());
        if (!server.getServer().isSameThread()) {
            return known == null ? NONE : known;
        }

        long now = server.getGameTime();
        if (known != null && now >= known.taken() && now - known.taken() < REFRESH) {
            return known;
        }

        Zones fresh = read(server, now);
        ZONES.put(server.dimension(), fresh);
        return fresh;
    }

    private static Zones read(ServerLevel level, long now) {
        LongOpenHashSet claymoreFront = new LongOpenHashSet();
        LongOpenHashSet harmlessMines = new LongOpenHashSet();
        if (SecurityCraftProtection.active()) {
            Block claymore = block("securitycraft:claymore");
            for (LevelChunk chunk : chunksNearBorya(level)) {
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    BlockState state = entity.getBlockState();
                    if (!SecurityCraftProtection.mine(state.getBlock()) || !armed(state)) {
                        continue;
                    }

                    BlockPos pos = entity.getBlockPos();
                    if (Boolean.FALSE.equals(call(call(entity, "getTargetingMode"), "allowsMobs"))) {
                        harmlessMines.add(pos.asLong());
                    } else if (state.is(claymore) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                        claymoreFront.addAll(claymoreFront(pos, state.getValue(BlockStateProperties.HORIZONTAL_FACING),
                            claymoreRange(entity)));
                    }
                }
            }
        }
        return new Zones(now, claymoreFront, harmlessMines);
    }

    private static Set<LevelChunk> chunksNearBorya(ServerLevel level) {
        Set<LevelChunk> chunks = new HashSet<>();
        for (BoryaEntity borya : level.getEntities(EntityTypeTest.forClass(BoryaEntity.class), BoryaEntity::isAlive)) {
            int centreX = borya.blockPosition().getX() >> 4;
            int centreZ = borya.blockPosition().getZ() >> 4;
            for (int x = centreX - CHUNKS; x <= centreX + CHUNKS; x++) {
                for (int z = centreZ - CHUNKS; z <= centreZ + CHUNKS; z++) {
                    LevelChunk full = level.getChunkSource().getChunkNow(x, z);
                    if (full != null) {
                        chunks.add(full);
                    }
                }
            }
        }
        return chunks;
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse(id));
    }

    private static int claymoreRange(BlockEntity claymore) {
        if (call(claymore, "customOptions") instanceof Object[] options) {
            for (Object option : options) {
                if ("range".equals(call(option, "getName")) && call(option, "get") instanceof Number range) {
                    return range.intValue();
                }
            }
        }
        return CLAYMORE_RANGE;
    }

    /** Открытый метод мода; нет объекта, метода или ответа - null и одна строка в лог на метод. */
    private static Object call(Object target, String method, Object... arguments) {
        if (target == null) {
            return null;
        }

        try {
            Class<?>[] types = new Class<?>[arguments.length];
            for (int index = 0; index < arguments.length; index++) {
                types[index] = arguments[index] instanceof Integer ? int.class : arguments[index].getClass();
            }
            return target.getClass().getMethod(method, types).invoke(target, arguments);
        } catch (InvocationTargetException | NoSuchMethodException | IllegalAccessException | LinkageError error) {
            if (BROKEN.add(target.getClass().getName() + "." + method)) {
                McFriend.LOGGER.warn("{}.{} is not available, the trap keeps its default settings for Borya",
                    target.getClass().getName(), method, error);
            }
            return null;
        }
    }

    record Zones(long taken, LongSet claymoreFront, LongSet harmlessMines) {
    }
}
