package net.donila.friend.task;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.donila.friend.move.Danger;
import net.donila.friend.move.Escape;
import net.donila.friend.move.Hazard;
import net.donila.friend.move.Heat;
import net.donila.friend.move.Moves;
import net.donila.friend.move.Route;
import net.donila.friend.move.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;

/**
 * Пара шагов прочь от злого, пока дороги к игроку или домой ещё нет: раньше он всё это время стоял под ударами.
 */
final class Aside {
    /** Ближе этого злой достаёт. */
    static final double NEAR = 3.0;
    /** Столько тиков он ждёт дорогу: обычная находится за один-два. */
    static final int WAIT = 6;
    /** Дольше этого не отбегает. */
    static final int TICKS = 30;
    /** Столько раз отбегает за один приказ, потом берётся за следующее: домой, в нору, в коробку. */
    static final int TIMES = 3;
    /** Столько тиков подряд с дорогой - и счёт отбегов начинается заново. */
    static final int ROAD_AGAIN = 40;
    private static final int ENOUGH = 6;
    private static final int RADIUS = 8;
    private static final int CELLS = 200;

    private Aside() {
    }

    enum Choice {
        /** Дорога есть, злой не рядом или ждать недолго. */
        NOTHING,
        STEP,
        GIVE_UP
    }

    /**
     * Сколько тиков он уже без дороги: с приказа идти, с прошлой попытки отбежать или с тика, когда дорога ещё была.
     * Последнее - потому, что ходок пересчитывает дорогу и сам, без нового приказа.
     */
    static long waited(long now, long sentIn, long asideIn, long roadIn) {
        return now - Math.max(sentIn, Math.max(asideIn, roadIn));
    }

    /** Дошёл: стоит у цели или (в саму клетку цели не встать) никуда не идёт, но уже рядом с игроком. */
    static boolean arrived(double toGoal, boolean going, boolean besideYou) {
        return toGoal <= 1.6 || !going && besideYou;
    }

    /** Сколько отбегов считать: после долгого пути по дороге прежние не в счёт. */
    static int timesAfter(int times, int roadTicks) {
        return roadTicks >= ROAD_AGAIN ? 0 : times;
    }

    /** searching - дорога ещё считается; waited - тиков без дороги. */
    static Choice choice(boolean hasRoad, boolean searching, long waited, double far, int times) {
        if (hasRoad || far > NEAR || searching && waited < WAIT) {
            return Choice.NOTHING;
        }

        return times < TIMES ? Choice.STEP : Choice.GIVE_UP;
    }

    /** С какой стороны обойти злого: где дальше от него и есть где встать; null - обход не лучше прямой дороги. */
    static <T> T side(double straight, double leftFar, T left, double rightFar, T right) {
        boolean leftGood = left != null && leftFar > straight;
        boolean rightGood = right != null && rightFar > straight;
        if (leftGood && rightGood) {
            return leftFar >= rightFar ? left : right;
        }

        return leftGood ? left : rightGood ? right : null;
    }

    /** Можно ли остаться рядом с игроком: злой не достаёт или игрок к злому ближе. */
    static boolean mayStay(double angryToHim, double angryToYou) {
        return angryToHim > NEAR || angryToHim > angryToYou;
    }

    /** Дальше ли клетка от злых, чем игрок: такая не бывает прямо на стороне злого. */
    static boolean away(BlockPos cell, BlockPos you, Danger angry) {
        return angry.far(cell) > angry.far(you);
    }

    /**
     * Где встать у игрока: обычное место за спиной, если дойти можно; иначе самое далёкое от злых из сухих, что дальше
     * от них, чем игрок; иначе ближайшее к игроку сухое. Прежнее место, пока годится, не меняет; null - места нет.
     */
    static BlockPos place(BlockPos usual, BlockPos before, List<BlockPos> dry, Predicate<BlockPos> reach, BlockPos you,
        Danger angry) {
        if (usual != null && reach.test(usual)) {
            return usual;
        }

        BlockPos farthest = null;
        BlockPos nearest = null;
        for (BlockPos cell : dry) {
            if (!reach.test(cell)) {
                continue;
            }

            if (away(cell, you, angry)) {
                if (cell.equals(before)) {
                    return cell;
                }

                farthest = farthest == null || angry.far(cell) > angry.far(farthest) ? cell : farthest;
            }

            nearest = nearest == null || cell.distSqr(you) < nearest.distSqr(you) ? cell : nearest;
        }

        return farthest != null ? farthest : nearest != null ? nearest : usual;
    }

    /** Клетки не дальше radius от игрока, куда он дойдёт посуху: шаг в сторону, вверх на один или вниз до трёх. */
    static Set<BlockPos> dryAround(BlockPos start, BlockPos you, int radius, Ground ground) {
        Set<BlockPos> been = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        been.add(start);
        next.add(start);
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                int x = at.getX() + side.getStepX();
                int z = at.getZ() + side.getStepZ();
                if (Math.abs(x - you.getX()) <= radius && Math.abs(z - you.getZ()) <= radius) {
                    BlockPos cell = ground.at(x, z, at.getY());
                    if (cell != null && been.add(cell)) {
                        next.add(cell);
                    }
                }
            }
        }

        return been;
    }

    /** Сухая клетка столбца рядом с высотой y; null - встать негде. */
    @FunctionalInterface
    interface Ground {
        BlockPos at(int x, int z, int y);
    }

    /** Вода и то, что ранит. */
    static Predicate<BlockPos> bad(BlockGetter level) {
        Heat heat = Heat.of(level);
        return cell -> Terrain.wet(level, cell) || Terrain.byThorns(level, cell) || heat.body(cell) < Heat.REACH;
    }

    /** Готовая дорога к месту у игрока; Route.NONE - не дойти или только вплотную к злому. */
    static Route roadTo(BlockGetter level, BlockPos start, Moves.Body body, Danger angry, BlockPos place) {
        Predicate<BlockPos> bad = bad(level);
        Hazard away = hazard(angry, bad);
        Hazard toPlace = new Hazard() {
            @Override
            public int body(BlockPos feet) {
                return feet.equals(place) ? 1 : 0;
            }

            @Override
            public double toll(BlockPos feet, double walkCost) {
                return away.toll(feet, walkCost);
            }
        };
        Route road = Escape.find(level, start, body, toPlace, 1, RADIUS + 2, CELLS);
        double close = Math.min(1.0, angry.far(start));
        boolean cannot = road.moves().stream().anyMatch(move -> bad.test(move.to()) || angry.far(move.to()) < close);
        return cannot ? Route.NONE : road;
    }

    /** Дорога, чтобы отбежать; Route.NONE - дальше от злых встать негде. */
    static Route road(BlockGetter level, BlockPos start, Moves.Body body, Danger angry) {
        Predicate<BlockPos> bad = bad(level);
        Route away = Escape.find(level, start, body, hazard(angry, bad), ENOUGH, RADIUS, CELLS);
        if (away.isEmpty() || away.moves().stream().anyMatch(move -> bad.test(move.to()))) {
            return Route.NONE;
        }

        BlockPos end = away.target(away.size() - 1);
        return angry.far(end) >= angry.far(start) + 1.0 ? away : Route.NONE;
    }

    /** Чем дальше от ближайшего злого, тем лучше; вода и то, что ранит, - не место. */
    static Hazard hazard(Danger angry, Predicate<BlockPos> bad) {
        return new Hazard() {
            @Override
            public int body(BlockPos feet) {
                return bad.test(feet) ? 0 : angry.body(feet);
            }

            @Override
            public double toll(BlockPos feet, double walkCost) {
                return bad.test(feet) ? 100.0 * walkCost : angry.toll(feet, walkCost);
            }
        };
    }
}
