package net.donila.friend.task;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.donila.friend.McFriend;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Починка грядок для {@link Farming}: какие клетки земли вскопать заново и что на них потом посадить.
 *
 * <p>Две подсказки. Затоптанная пашня: когда кто-то (не Боря, его прыжки пашню не портят, см.
 * {@code mixin/FarmlandLanding}) затоптал грядку, клетка и культура на ней запоминаются. Пропуск в грядках: голая
 * земля, которую с трёх сторон окружает пашня, или дырка в ряду, продолжающемся с обеих сторон. Сплошная полоса
 * земли между рядами - дорожка, её не трогаем. Память короткая и не сохраняется: после перезапуска остаются только
 * пропуски, видные по самим грядкам.
 */
public final class GardenRepair {
    private static final int MAX_TILES = 64;
    private static final long FORGET_AFTER = 3 * 24000L;

    private record Tile(Block crop, long when) {
    }

    private static final Map<ServerLevel, LinkedHashMap<BlockPos, Tile>> TILES = new WeakHashMap<>();

    private GardenRepair() {
    }

    /** Пашню затоптали: вызывается перед тем, как ваниль превратит её в землю. */
    public static void trampled(Level level, BlockPos farmland) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        Block above = server.getBlockState(farmland.above()).getBlock();
        Block crop = Farming.SOWING.containsValue(above) ? above : null;
        remember(server, farmland, crop);
        McFriend.LOGGER.info("Боря: запомнил затоптанную грядку {} ({})", farmland.toShortString(),
            crop == null ? "пустая" : crop.getName().getString());
    }

    /** Клетка {@code soil} - земля, которую стоит вскопать: затоптанная грядка или пропуск в грядках. */
    static boolean restores(ServerLevel level, BlockPos soil) {
        if (!emptySoil(level, soil)) {
            return false;
        }
        return tiles(level).containsKey(soil) || gap(level, soil);
    }

    /** Боря вскопал {@code soil} по {@link #restores}: запомнить, что сажать, если затоптанная культура неизвестна. */
    static void tilled(ServerLevel level, BlockPos soil) {
        Tile known = tiles(level).get(soil);
        if (known == null || known.crop() == null) {
            remember(level, soil, neighbourCrop(level, soil));
        }
    }

    /** Культура, которую надо вернуть на пашню {@code farmland}, или {@code null}, если любая. */
    static Block crop(ServerLevel level, BlockPos farmland) {
        Tile tile = tiles(level).get(farmland);
        return tile == null ? null : tile.crop();
    }

    static void planted(ServerLevel level, BlockPos farmland) {
        tiles(level).remove(farmland);
    }

    private static void remember(ServerLevel level, BlockPos pos, Block crop) {
        LinkedHashMap<BlockPos, Tile> tiles = tiles(level);
        tiles.remove(pos);
        tiles.put(pos.immutable(), new Tile(crop, level.getGameTime()));
        while (tiles.size() > MAX_TILES) {
            tiles.remove(tiles.keySet().iterator().next());
        }
    }

    private static LinkedHashMap<BlockPos, Tile> tiles(ServerLevel level) {
        return TILES.computeIfAbsent(level, key -> new LinkedHashMap<>());
    }

    /** Забыть старое и то, что чинить уже нечего. Раз за обход грядок, а не на каждую клетку. */
    static void forgetResolved(ServerLevel level) {
        long now = level.getGameTime();
        for (Iterator<Map.Entry<BlockPos, Tile>> it = tiles(level).entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Tile> entry = it.next();
            BlockPos pos = entry.getKey();
            boolean stale = now < entry.getValue().when() || now - entry.getValue().when() >= FORGET_AFTER;
            // Застроили, залили или выкопали - чинить там больше нечего.
            boolean gone = level.isLoaded(pos) && !emptySoil(level, pos) && !level.getBlockState(pos).is(Blocks.FARMLAND);
            if (stale || gone) {
                it.remove();
            }
        }
    }

    private static boolean farmland(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockState(pos).is(Blocks.FARMLAND);
    }

    private static boolean emptySoil(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos)
            && (level.getBlockState(pos).is(Blocks.DIRT) || level.getBlockState(pos).is(Blocks.GRASS_BLOCK))
            && level.getBlockState(pos.above()).isAir();
    }

    private static boolean gap(ServerLevel level, BlockPos pos) {
        int neighbours = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (farmland(level, pos.relative(side))) {
                neighbours++;
            }
        }
        return neighbours >= 3
            || rowGap(level, pos, Direction.EAST, Direction.NORTH)
            || rowGap(level, pos, Direction.NORTH, Direction.EAST);
    }

    private static boolean between(ServerLevel level, BlockPos pos, Direction along) {
        return farmland(level, pos.relative(along)) && farmland(level, pos.relative(along.getOpposite()));
    }

    private static boolean rowGap(ServerLevel level, BlockPos pos, Direction along, Direction across) {
        if (!between(level, pos, along)) {
            return false;
        }
        for (Direction side : new Direction[]{across, across.getOpposite()}) {
            BlockPos next = pos.relative(side);
            if (emptySoil(level, next) && between(level, next, along)) {
                return false;
            }
        }
        // Две грядки по краям - ещё не ряд: ряд должен продолжаться хотя бы с одной стороны.
        return farmland(level, pos.relative(along, 2)) || farmland(level, pos.relative(along.getOpposite(), 2));
    }

    private static Block neighbourCrop(ServerLevel level, BlockPos soil) {
        Map<Block, Integer> votes = new LinkedHashMap<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = soil.relative(side);
            if (!farmland(level, next)) {
                continue;
            }
            Block crop = level.getBlockState(next.above()).getBlock();
            if (Farming.SOWING.containsValue(crop)) {
                votes.merge(crop, 1, Integer::sum);
            }
        }
        Block best = null;
        int most = 0;
        for (Map.Entry<Block, Integer> vote : votes.entrySet()) {
            if (vote.getValue() > most) {
                best = vote.getKey();
                most = vote.getValue();
            }
        }
        return best;
    }
}
