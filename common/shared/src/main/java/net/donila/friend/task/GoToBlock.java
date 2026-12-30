package net.donila.friend.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.move.Terrain;
import net.donila.friend.move.TrapZones;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Колесо «Иди к этому блоку» (навык {@link BoryaSkills#GO_TO_BLOCK}): игрок смотрит на блок, Боря подходит к нему,
 * встаёт рядом и стоит {@link #STAY} тиков, глядя на блок. Блок он не ломает и не трогает: место, где встать, - пустая
 * клетка с опорой у той грани, на которую смотрит игрок (или у соседних граней), а путь - обычный, без копания.
 *
 * <p>Луч - на сервере, от глаз игрока на {@link #LOOK} блоков, как у «Засыпь эту яму»: в пакетах колеса ничего не
 * меняется. Просьба не сохраняется: после перезапуска её надо повторить.
 */
public final class GoToBlock implements Task {
    public static final String GO = "к_блоку";
    public static final String STOP = "к_блоку_хватит";
    static final int RANK = 13;
    private static final double LOOK = 32.0;
    private static final double BORYA_FAR = 64.0;
    private static final int DROP = 3;
    private static final double ARRIVED = 0.8;
    private static final int STAY = 600;
    private static final int GIVE_UP = 1200;
    private static final int STUCK = 200;
    private static final double DRIFTED = 2.5;
    private static final ResourceLocation ACCEPT = Lines.GO_TO_BLOCK_ACCEPT;
    private static final ResourceLocation FAIL = Lines.GO_TO_BLOCK_FAIL;

    private BlockPos target;
    private BlockPos spot;
    private ServerLevel level;
    private long askedAt;
    private UUID askedBy;
    private long arrivedAt = -1L;
    private double nearest;
    private int lastProgress;
    private final Parcel parcel = new Parcel();

    // --- Колесо ---

    private record Aim(BlockPos target, BlockPos spot, String refusal) {
        static Aim refused(String why) {
            return new Aim(null, null, why);
        }
    }

    public static void wheel(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer, String wait) {
        if (!BoryaSkills.goToBlock()) {
            return;
        }
        GoToBlock job = borya.tasks().find(GoToBlock.class);
        if (job == null) {
            return;
        }
        String cannot = borya.walled() != null
            ? "Боря замурован"
            : (borya.inFaint()
                ? "Боря в обмороке"
                : (borya.isSleeping()
                    ? "Боря спит"
                    : (borya.angry() && borya.angryRefusal()
                        ? "Боря злится"
                        : (borya.mine().locked() ? "Сначала выйдите из шахты" : wait))));
        if (cannot.isEmpty()) {
            String refusal = aim(player, borya).refusal();
            cannot = refusal == null ? "" : refusal;
        }
        answer.add(new WheelShow.Answer(GO, "Иди к этому блоку", cannot.isEmpty(), cannot, Wheel.INTERACTION));
        if (job.target != null) {
            answer.add(new WheelShow.Answer(STOP, "Можешь не стоять тут", true, "", Wheel.INTERACTION));
        }
    }

    public static boolean isChoice(String id) {
        return GO.equals(id) || STOP.equals(id);
    }

    public static boolean choice(ServerPlayer player, BoryaEntity borya, String id) {
        GoToBlock job = borya.tasks().find(GoToBlock.class);
        if (job == null) {
            return false;
        }
        if (STOP.equals(id)) {
            McFriend.LOGGER.info("Боря: колесо — «Можешь не стоять тут»");
            job.clear();
            return true;
        }
        Aim aim = aim(player, borya);
        if (aim.refusal() != null) {
            return false;
        }
        job.target = aim.target();
        job.spot = aim.spot();
        job.level = player.serverLevel();
        job.askedAt = job.level.getGameTime();
        job.askedBy = player.getUUID();
        job.arrivedAt = -1L;
        job.nearest = Double.MAX_VALUE;
        borya.eyes().lookedAround2(Vec3.atCenterOf(aim.target()), 30);
        McFriend.LOGGER.info("Боря: колесо — «Иди к этому блоку» {} ({}), встану на {}, для {}",
            aim.target().toShortString(), job.level.getBlockState(aim.target()).getBlock().getName().getString(),
            aim.spot().toShortString(), player.getName().getString());
        say(borya, ACCEPT);
        return true;
    }

    /** Блок под прицелом игрока и место рядом с ним, где Боря встанет; или почему нельзя (подпись для колеса). */
    private static Aim aim(ServerPlayer player, BoryaEntity borya) {
        ServerLevel level = player.serverLevel();
        if (borya.level() != level) {
            return Aim.refused("Боря слишком далеко");
        }
        Vec3 eye = player.getEyePosition();
        Vec3 far = eye.add(player.getViewVector(1.0F).scale(LOOK));
        BlockHitResult hit = level.clip(new ClipContext(eye, far, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || !level.isLoaded(hit.getBlockPos())) {
            return Aim.refused("Посмотри на блок");
        }
        BlockPos target = hit.getBlockPos().immutable();
        if (borya.position().distanceTo(Vec3.atCenterOf(target)) > BORYA_FAR) {
            return Aim.refused("Боря слишком далеко");
        }
        BlockPos spot = spot(level, borya, target, hit.getDirection());
        return spot == null ? Aim.refused("К блоку не подойти") : new Aim(target, spot, null);
    }

    /**
     * Где встать: сначала у грани под прицелом, потом у боковых граней (ближние к Боре раньше), потом на самом блоке.
     * От каждой пустой клетки - вниз до опоры, не больше {@link #DROP} блоков.
     */
    private static BlockPos spot(ServerLevel level, BoryaEntity borya, BlockPos target, Direction face) {
        List<BlockPos> starts = new ArrayList<>();
        starts.add(target.relative(face));
        List<BlockPos> sides = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (side != face) {
                sides.add(target.relative(side));
            }
        }
        sides.sort(Comparator.comparingDouble(pos -> borya.distanceToSqr(Vec3.atBottomCenterOf(pos))));
        starts.addAll(sides);
        starts.add(target.above());
        for (BlockPos start : starts) {
            BlockPos feet = footing(level, borya, target, start);
            if (feet != null) {
                return feet;
            }
        }
        return null;
    }

    private static BlockPos footing(ServerLevel level, BoryaEntity borya, BlockPos target, BlockPos start) {
        for (int drop = 0; drop <= DROP; drop++) {
            BlockPos feet = start.below(drop);
            if (!level.isLoaded(feet) || feet.equals(target)) {
                return null;
            }
            if (Terrain.standable(level, feet, borya.getBbHeight())) {
                return feet.immutable();
            }
            if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) {
                return null;
            }
        }
        return null;
    }

    private static void say(BoryaEntity borya, ResourceLocation kind) {
        borya.said().forgets(kind);
        Remark.say2(borya, kind, null);
    }

    // --- Дело ---

    @Override
    public String name() {
        return "идёт к блоку";
    }

    @Override
    public String doing() {
        if (this.target == null) {
            return "";
        }
        return this.arrivedAt < 0L ? this.target.toShortString() : "стоит у " + this.target.toShortString();
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public UUID doneFor(BoryaEntity who) {
        return this.target == null ? null : this.askedBy;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        return this.target != null && who.level() == this.level && who.isAlive() && !who.perished() && !who.isSleeping()
            && !who.inFaint() && who.walled() == null;
    }

    @Override
    public void begin(BoryaEntity who) {
        this.lastProgress = who.tickCount;
        this.nearest = Double.MAX_VALUE;
        this.parcel.reset();
    }

    @Override
    public void tick(BoryaEntity who) {
        if (this.target == null || who.level() != this.level) {
            return;
        }
        long now = this.level.getGameTime();
        Vec3 place = Vec3.atBottomCenterOf(this.spot);
        double horizontal = Math.hypot(who.getX() - place.x, who.getZ() - place.z);
        double vertical = Math.abs(who.getY() - place.y);

        if (this.arrivedAt >= 0L) {
            if (TrapZones.byCoil(this.level, who.blockPosition())) {
                // Дошёл, как просили, но стоять под током не станет: дальше его выводит LeavesCoil.
                McFriend.LOGGER.info("Боря: у блока {} бьёт катушка Теслы, не стою тут", this.target.toShortString());
                this.clear();
                return;
            }
            if (now - this.arrivedAt >= STAY) {
                McFriend.LOGGER.info("Боря: постоял у блока {}, пошёл дальше", this.target.toShortString());
                this.clear();
                return;
            }
            if (horizontal > DRIFTED || vertical > DRIFTED) {
                // Оттолкнули или отошёл подраться: вернуться на место, сколько осталось - достоит.
                this.arrivedAt = -1L;
                this.askedAt = now;
                this.lastProgress = who.tickCount;
                this.nearest = Double.MAX_VALUE;
                return;
            }
            Gaze.eye3(who, Vec3.atCenterOf(this.target));
            return;
        }

        if (horizontal <= ARRIVED && vertical < 1.2) {
            who.stop();
            this.parcel.reset();
            this.arrivedAt = now;
            Gaze.eye3(who, Vec3.atCenterOf(this.target));
            McFriend.LOGGER.info("Боря: дошёл до блока {} за {} с", this.target.toShortString(), (now - this.askedAt) / 20L);
            return;
        }

        double distance = who.position().distanceTo(place);
        if (distance < this.nearest - 0.5) {
            this.nearest = distance;
            this.lastProgress = who.tickCount;
        }
        if (now - this.askedAt > GIVE_UP || who.tickCount - this.lastProgress > STUCK) {
            McFriend.LOGGER.info("Боря: к блоку {} не дошёл (осталось {} бл), бросил", this.target.toShortString(),
                String.format(Locale.ROOT, "%.1f", distance));
            say(who, FAIL);
            this.clear();
            return;
        }
        this.parcel.toward(who, this.spot, place, 0.5);
    }

    @Override
    public void end(BoryaEntity who) {
        if (this.parcel.go2(who)) {
            who.stop();
        }
        this.parcel.reset();
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.target == null;
    }

    private void clear() {
        this.target = null;
        this.spot = null;
        this.arrivedAt = -1L;
    }
}
