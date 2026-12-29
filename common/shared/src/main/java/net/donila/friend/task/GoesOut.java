package net.donila.friend.task;

import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.move.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class GoesOut implements Task {
    static final int RANK = 57;
    static final int STEP = 8;
    static final int DOWN = 3;
    static final double ANGRY_NEAREST = 8.0;
    private static final double DIAGONALLY = Math.sqrt(2.0);
    static final int SEARCH_EVERY = 5;
    static final int RUN = 160;
    static final int NOT_SEARCH = 60;
    /** Ближе этого к середине воды - последний шаг сам, без поиска пути. */
    private static final double STEP_IN = 1.5;
    /** Сколько раз ещё идти к воде, если ноги встали, не дойдя, и не чаще чем раз в столько тиков. */
    private static final int AGAIN = 3;
    private static final int AGAIN_EVERY = 20;
    private int again;
    private int sentIn;
    private int trip = -1;
    private boolean stepping;
    private BlockPos whereTo;
    private boolean underRain;
    private int with;
    private int searchIn = -1073741824;
    private BlockPos found2;
    private int notSearchTo;
    private boolean ended;

    @Override
    public String name() {
        return "тушится";
    }

    @Override
    public int rank() {
        return 57;
    }

    @Override
    public String doing() {
        return this.underRain ? "горит, бежит под дождь" : "горит, бежит в воду";
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (who.isOnFire()
            && !who.isInWater()
            && !who.isInLava()
            && !who.isSleeping()
            && !who.inFaint()
            && !who.isPassenger()
            && who.tickCount >= this.notSearchTo) {
            Task task2 = who.tasks().current();
            if (!(task2 instanceof Fight)
                && !who.fightHimNow()
                && !(task2 instanceof Foe foe && !foe.conduct2())
                && !(task2 instanceof Faint)
                && !(task2 instanceof Fallen)
                && !(task2 instanceof WalledIn)
                && who.enemy().aim(who) == null
                && who.enemy().nearest2(who, 8.0) == null) {
                if (who.tickCount - this.searchIn >= 5) {
                    this.searchIn = who.tickCount;
                    this.found2 = whereTo(who);
                }

                return this.found2 != null;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    static BlockPos whereTo(BoryaEntity who) {
        Level world3 = who.level();
        double growth = who.getBbHeight();
        boolean rain = world3.isRaining();
        BlockPos startN = who.blockPosition();
        PriorityQueue<GoesOut.Path> queue = new PriorityQueue<>((a, b) -> Double.compare(a.block(), b.block()));
        Map<BlockPos, Double> better = new HashMap<>();
        queue.add(new GoesOut.Path(startN, 0.0));
        better.put(startN, 0.0);

        while (!queue.isEmpty()) {
            GoesOut.Path p = queue.poll();
            BlockPos where = p.where();
            if (!(p.block() > better.getOrDefault(where, Double.MAX_VALUE))) {
                if (p.block() > 0.0 && (Terrain.wet(world3, where) || rain && world3.isRainingAt(where.above()))) {
                    return where;
                }

                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx != 0 || dz != 0) {
                            boolean DIAGONALLY = dx != 0 && dz != 0;
                            if (!DIAGONALLY || free(world3, where.offset(dx, 0, 0)) && free(world3, where.offset(0, 0, dz))) {
                                double block = p.block() + (DIAGONALLY ? GoesOut.DIAGONALLY : 1.0);
                                BlockPos nearby = block <= 8.0 ? next(world3, where.offset(dx, 0, dz), growth) : null;
                                if (nearby != null && block < better.getOrDefault(nearby, Double.MAX_VALUE)) {
                                    better.put(nearby, block);
                                    queue.add(new GoesOut.Path(nearby, block));
                                }
                            }
                        }
                    }
                }
            }
        }

        return null;
    }

    private static boolean free(Level world3, BlockPos cell) {
        return Terrain.passable(world3, cell) && Terrain.passable(world3, cell.above());
    }

    private static BlockPos next(Level world3, BlockPos cell, double growth) {
        if (fit(world3, cell, growth)) {
            return cell;
        }

        if (Terrain.passable(world3, cell.above(2)) && fit(world3, cell.above(), growth)) {
            return cell.above();
        }

        if (!Terrain.passable(world3, cell)) {
            return null;
        }

        for (int down = 1; down <= 3; down++) {
            BlockPos lower = cell.below(down);
            if (fit(world3, lower, growth)) {
                return lower;
            }

            if (!Terrain.passable(world3, lower)) {
                return null;
            }
        }

        return null;
    }

    private static boolean fit(Level world3, BlockPos feet, double growth) {
        return Terrain.wet(world3, feet) && Terrain.passable(world3, feet.above()) || Terrain.standable(world3, feet, growth);
    }

    @Override
    public void begin(BoryaEntity who) {
        this.with = who.tickCount;
        this.ended = false;
        this.whereTo = this.found2 != null ? this.found2 : whereTo(who);
        if (this.whereTo == null) {
            this.ended = true;
        } else {
            this.underRain = !Terrain.wet(who.level(), this.whereTo);
            this.again = 0;
            this.stepping = false;
            who.swimming(true);
            if (!this.goes(who)) {
                this.ended = true;
                this.notSearchTo = who.tickCount + 60;
            } else {
                McFriend.LOGGER.info("Боря: горю — бегу {} {}", this.underRain ? "под дождь" : "в воду", this.whereTo.toShortString());
            }
        }
    }

    @Override
    public void tick(BoryaEntity who) {
        if (!who.isOnFire()) {
            McFriend.LOGGER.info("Боря: потушился за {} тиков{}", who.tickCount - this.with, who.isInWater() ? ", в воде" : "");
            this.ended = true;
        } else {
            if (who.tickCount - this.with > 160) {
                McFriend.LOGGER.info("Боря: горю — к {} не добежал за {} с, бросаю", this.whereTo.toShortString(), 8);
                this.ended = true;
                this.notSearchTo = who.tickCount + 60;
            } else if (!this.underRain && !who.isInWater()) {
                if (who.goalsMove() == null) {
                    this.stepsIn(who);
                } else if ((who.getRoute() == null || who.getRoute().moves().isEmpty()) && this.waterNextCell(who)) {
                    // Вода в соседней клетке, а путь ещё ищется (на занятом сервере - секунды): шагает без него.
                    who.stop();
                    this.stepsIn(who);
                }
            }
        }
    }

    // Рядом по стороне, не наискосок: угол между клетками мешать не может.
    private boolean waterNextCell(BoryaEntity who) {
        BlockPos feet = who.blockPosition();
        int sideways = Math.abs(feet.getX() - this.whereTo.getX()) + Math.abs(feet.getZ() - this.whereTo.getZ());
        return sideways <= 1 && Math.abs(feet.getY() - this.whereTo.getY()) <= 1;
    }

    /**
     * Ноги встали, а он ещё горит и сухой: «дошёл» засчитывается и на краю клетки с водой (рядом с грядкой он стоит
     * почти вровень с ней). Последний шаг - прямо к середине воды, как в портал ({@link IntoPortal}); далеко - идёт
     * ещё раз.
     */
    private void stepsIn(BoryaEntity who) {
        Vec3 middle = Vec3.atBottomCenterOf(this.whereTo);
        double flat = Math.hypot(middle.x - who.getX(), middle.z - who.getZ());
        if (flat <= STEP_IN && Math.abs(middle.y - who.getY()) <= 1.2) {
            if (!this.stepping) {
                this.stepping = true;
                McFriend.LOGGER.info("Боря: горю — стою у края воды, шагаю в неё, {}", this.whereTo.toShortString());
            }
            who.getMoveControl().setWantedPosition(middle.x, middle.y, middle.z, 1.0);
        } else if (this.again < AGAIN && who.tickCount - this.sentIn >= AGAIN_EVERY) {
            this.again++;
            this.goes(who);
        }
    }

    private boolean goes(BoryaEntity who) {
        this.sentIn = who.tickCount;
        boolean goes = who.sendTo(this.whereTo);
        this.trip = who.trip();
        return goes;
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended || !who.isOnFire();
    }

    @Override
    public void end(BoryaEntity who) {
        who.swimming(false);
        // Только свой поход: приказ игрока или бегство от жара, перебившие дело, уже ведут его в другое место.
        if (who.trip() == this.trip) {
            who.stop();
        }
        this.whereTo = null;
        this.found2 = null;
    }

    private record Path(BlockPos where, double block) {
    }
}
