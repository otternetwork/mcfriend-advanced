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
 * {@code mixin/FarmlandLanding}) затоптал грядку, клетка и культура на ней запоминаются. Пропуск в грядках: одна
 * клетка голой земли, у которой пашня со всех четырёх сторон. Правила «пашня с трёх сторон» и «дырка в ряду» у MrGlany
 * мы не берём: дорожка в одну клетку между рядами - это земля с пашней с двух сторон, и как только одна её клетка
 * становилась пашней (или у края поля была третья грядка), соседняя получала третью сторону, и дорожка вскапывалась
 * целиком. У клетки дорожки никогда нет пашни со всех сторон. Память короткая и не сохраняется: после перезапуска
 * остаются только пропуски, видные по самим грядкам.
 *
 * <p>Ещё здесь помнится, что росло на грядке, с которой он собрал урожай: большое поле он сперва собирает целиком, и
 * по соседям уже не видно, что где было. Такую клетку он только засевает; если игрок сделал из неё дорожку, заново не
 * вскапывает.
 */
public final class GardenRepair {
    private static final int MAX_TILES = 512;
    private static final long FORGET_AFTER = 3 * 24000L;

    private record Tile(Block crop, long when, boolean retill) {
    }

    private static final Map<ServerLevel, LinkedHashMap<BlockPos, Tile>> TILES = new WeakHashMap<>();

    private GardenRepair() {
    }

    /** Пашню затоптали: вызывается перед тем, как ваниль превратит её в землю. */
    public static void trampled(Level level, BlockPos farmland) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        Block crop = sownCrop(server.getBlockState(farmland.above()).getBlock());
        if (crop == null) {
            crop = crop(server, farmland);
        }
        remember(server, farmland, crop, true);
        McFriend.LOGGER.info("Боря: запомнил затоптанную грядку {} ({})", farmland.toShortString(),
            crop == null ? "пустая" : crop.getName().getString());
    }

    /** Боря собрал урожай {@code grown} с пашни {@code farmland}: запомнить, что посадить на неё снова. */
    static void harvested(ServerLevel level, BlockPos farmland, Block grown) {
        Block crop = sownCrop(grown);
        if (crop != null) {
            remember(level, farmland, crop, false);
        }
    }

    /** Клетка {@code soil} - земля, которую стоит вскопать: затоптанная грядка или пропуск в грядках. */
    static boolean restores(ServerLevel level, BlockPos soil) {
        if (!emptySoil(level, soil)) {
            return false;
        }
        Tile known = tiles(level).get(soil);
        return known != null && known.retill() || gap(level, soil);
    }

    /** Боря вскопал {@code soil} по {@link #restores}: запомнить, что сажать, если затоптанная культура неизвестна. */
    static void tilled(ServerLevel level, BlockPos soil) {
        Tile known = tiles(level).get(soil);
        if (known == null || known.crop() == null) {
            remember(level, soil, neighbourCrop(level, soil), true);
        }
    }

    /** Что сажать на пашню {@code farmland}: что на ней росло, иначе что растёт у соседей, иначе {@code null} - любое. */
    static Block expectedCrop(ServerLevel level, BlockPos farmland) {
        Block known = crop(level, farmland);
        return known != null ? known : neighbourCrop(level, farmland);
    }

    private static Block crop(ServerLevel level, BlockPos farmland) {
        Tile tile = tiles(level).get(farmland);
        return tile == null ? null : tile.crop();
    }

    /** Блок посева для того, что стоит на грядке, или {@code null}, если сажать это он не умеет. */
    private static Block sownCrop(Block grown) {
        Block crop = grown == Blocks.TORCHFLOWER ? Blocks.TORCHFLOWER_CROP : grown;
        return Farming.SOWING.containsValue(crop) ? crop : null;
    }

    static void planted(ServerLevel level, BlockPos farmland) {
        tiles(level).remove(farmland);
    }

    private static void remember(ServerLevel level, BlockPos pos, Block crop, boolean retill) {
        LinkedHashMap<BlockPos, Tile> tiles = tiles(level);
        tiles.remove(pos);
        tiles.put(pos.immutable(), new Tile(crop, level.getGameTime(), retill));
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
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!farmland(level, pos.relative(side))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Чего больше на грядках вокруг. Смотрит на две клетки в каждую сторону, ближняя весит вдвое больше: в поле из
     * чередующихся рядов ближние соседи дают ничью, а дальние решают её в пользу своего ряда.
     */
    private static Block neighbourCrop(ServerLevel level, BlockPos soil) {
        Map<Block, Integer> votes = new LinkedHashMap<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int distance = 1; distance <= 2; distance++) {
                BlockPos next = soil.relative(side, distance);
                if (!farmland(level, next)) {
                    continue;
                }
                Block crop = sownCrop(level.getBlockState(next.above()).getBlock());
                if (crop != null) {
                    votes.merge(crop, 3 - distance, Integer::sum);
                }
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
