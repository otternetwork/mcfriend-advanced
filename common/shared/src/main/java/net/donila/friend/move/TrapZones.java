package net.donila.friend.move;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
// Immersive Engineering: включённая катушка Теслы бьёт током случайного живого в 6 блоках (в слабом режиме - в 3).
// Её зона - наценка к пути, а не запрет: иначе Боря не вышел бы из неё и не дошёл бы до дела или игрока внутри.
public final class TrapZones {
    private static final int REFRESH = 100;
    /** Кусков в каждую сторону: столько же берёт снимок для поиска пути (160 блоков). */
    private static final int CHUNKS = 10;
    /** Дальность клеймора, если мод её не отдал: его значение по умолчанию. */
    private static final int CLAYMORE_RANGE = 5;
    private static final int COIL_RADIUS = 6;
    /** Шаг в зоне катушки стоит как столько лишних шагов. */
    private static final double COIL_TOLL = 8.0;
    private static final Zones NONE = new Zones(0L, LongSets.EMPTY_SET, LongSets.EMPTY_SET, List.of());
    private static final Map<ResourceKey<Level>, Zones> ZONES = new ConcurrentHashMap<>();
    private static final Set<String> BROKEN = ConcurrentHashMap.newKeySet();
    private static boolean securityCraft;
    private static boolean immersiveEngineering;

    private TrapZones() {
    }

    public static void register() {
        ZONES.clear();
        BROKEN.clear();
        securityCraft = Platform.get().isModLoaded("securitycraft");
        immersiveEngineering = Platform.get().isModLoaded("immersiveengineering");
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

    /** Включённые катушки Теслы вокруг: поиск пути берёт их один раз, в начале. */
    static List<Coil> coils(BlockGetter level) {
        return zones(level).coils();
    }

    /** Включённая катушка достаёт сюда или в соседнюю клетку: без дела Боря тут не стоит. */
    public static boolean byCoil(BlockGetter level, BlockPos feet) {
        for (Coil coil : coils(level)) {
            if (coil.reaches(feet, 1)) {
                return true;
            }
        }
        return false;
    }

    /** Наценка за шаг в эту клетку. */
    static double toll(List<Coil> coils, BlockPos feet, double walkCost) {
        for (Coil coil : coils) {
            if (coil.reaches(feet)) {
                return COIL_TOLL * walkCost;
            }
        }
        return 0.0;
    }

    /** Мина не обезврежена кусачками. */
    static boolean armed(BlockState state) {
        Property<?> deactivated = state.getBlock().getStateDefinition().getProperty("deactivated");
        return !(deactivated instanceof BooleanProperty off) || !state.getValue(off);
    }

    /**
     * Клетки, по которым бьёт клеймор (его дальность считается вместе с его собственной клеткой), и ещё одна за ними:
     * срезая угол по диагонали, Боря иначе задел бы край.
     */
    static LongSet claymoreFront(BlockPos claymore, Direction facing, int range) {
        LongOpenHashSet front = new LongOpenHashSet();
        for (int step = 1; step <= range; step++) {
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
        if (!securityCraft && !immersiveEngineering || !(level instanceof ServerLevel server)) {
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
        List<Coil> coils = new ArrayList<>();
        Block claymore = block("securitycraft:claymore");
        Block teslaCoil = block("immersiveengineering:tesla_coil");
        for (LevelChunk chunk : chunksNearBorya(level)) {
            for (BlockEntity entity : chunk.getBlockEntities().values()) {
                BlockState state = entity.getBlockState();
                BlockPos pos = entity.getBlockPos();
                if (immersiveEngineering && state.is(teslaCoil)) {
                    // Нужны сигнал и хоть какая-то энергия; у верхней половины катушки энергии нет никогда.
                    if (Boolean.TRUE.equals(call(entity, "canRun", 1))) {
                        coils.add(new Coil(pos.immutable(), lowPower(entity) ? COIL_RADIUS / 2 : COIL_RADIUS));
                    }
                } else if (SecurityCraftProtection.mine(state.getBlock()) && armed(state)) {
                    if (Boolean.FALSE.equals(call(call(entity, "getTargetingMode"), "allowsMobs"))) {
                        harmlessMines.add(pos.asLong());
                    } else if (state.is(claymore) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                        claymoreFront.addAll(claymoreFront(pos, state.getValue(BlockStateProperties.HORIZONTAL_FACING),
                            claymoreRange(entity)));
                    }
                }
            }
        }
        return new Zones(now, claymoreFront, harmlessMines, List.copyOf(coils));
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

    private static boolean lowPower(BlockEntity teslaCoil) {
        try {
            return teslaCoil.getClass().getField("lowPower").getBoolean(teslaCoil);
        } catch (ReflectiveOperationException absent) {
            return false;
        }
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
                McFriend.LOGGER.warn("{}.{} is not available, Borya assumes the default settings of the block",
                    target.getClass().getName(), method, error);
            }
            return null;
        }
    }

    record Zones(long taken, LongSet claymoreFront, LongSet harmlessMines, List<Coil> coils) {
    }

    /** Включённая катушка Теслы. */
    record Coil(BlockPos at, int radius) {
        /** Достанет ли до стоящего в этой клетке: мод берёт куб вокруг катушки, задевает и голову. */
        boolean reaches(BlockPos feet) {
            return this.reaches(feet, 0);
        }

        /** spare - на столько клеток дальше самой зоны. */
        boolean reaches(BlockPos feet, int spare) {
            int reach = this.radius + spare;
            int above = feet.getY() - this.at.getY();
            return Math.abs(feet.getX() - this.at.getX()) <= reach
                && Math.abs(feet.getZ() - this.at.getZ()) <= reach
                && above <= reach && above >= -reach - 1;
        }
    }
}
