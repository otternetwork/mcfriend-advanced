package net.donila.friend.task;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.platform.Platform;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.skills.OpenSkills;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.wheel.Wheel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Охрана сна (навык {@link BoryaSkills#SLEEP_GUARD}): игроку нельзя лечь, потому что рядом монстры, - Боря идёт и
 * разгоняет их, чтобы тот выспался. Любой игрок, по одной кровати за раз.
 *
 * <p>Когда: игрок лёг, а ванильная проверка откажет «Отдыхать нельзя: поблизости монстры» (событие сна в кровати,
 * {@link #triedToSleep}); или ночью игрок спит либо стоит у кровати, а в той же коробке есть такие монстры (Боря сам
 * проверяет раз в {@link #SCAN_EVERY} тиков, пока свободен). Коробка и монстры - как у ванили
 * ({@code ServerPlayer.startSleepInBed}): {@code Monster} в 8 блоках по горизонтали и 5 по высоте от кровати, у которых
 * {@code isPreventingPlayerRest} (зомби-пиглин - только злой на этого игрока).
 *
 * <p>Драку ведёт обычный {@link Fight}: он берёт монстра из коробки через {@link #target} и только если взял бы его
 * сам ({@link Fight#willTake} - навык боя, усталость, сила против этого моба с учётом здоровья, оружия и
 * брони), а страх и бегство остаются у {@link Foe}. Крипера без навыка «крипер» Боря не тянет (вес 1000 в
 * {@link Confidence}), поэтому и здесь не трогает; с навыком дерётся с ним как обычно, отскакивая от шипящего. Дальше
 * коробки за монстром не гонится ({@link #leftBox}), а это дело само ведёт его только к монстрам в коробке.
 * Монстры, которых он не возьмёт, - реплика {@link Lines#SLEEP_GUARD_CANNOT}. Ничего не сохраняется.
 */
public final class SleepGuard implements Task {
    // Выше «Иди к этому блоку» и работы, ниже драки и страха.
    static final int RANK = 14;
    // Ванильная коробка проверки (ServerPlayer.startSleepInBed).
    private static final double BOX_SIDE = 8.0;
    private static final double BOX_UP = 5.0;
    // Ванильная досягаемость кровати (Player.isReachableBedBlock).
    private static final double BED_REACH_SIDE = 3.0;
    private static final double BED_REACH_UP = 2.0;
    private static final double BORYA_FAR = 48.0;
    private static final double SEES = 16.0;
    private static final int SCAN_EVERY = 40;
    private static final int NEAR_BED = 2;
    private static final int LASTS = 2400;
    private static final int STUCK = 300;
    private static final int PAUSE_DONE = 100;
    private static final int PAUSE_CANNOT = 600;
    private static final ResourceLocation GO = Lines.SLEEP_GUARD_GO;
    private static final ResourceLocation DONE = Lines.SLEEP_GUARD_DONE;
    private static final ResourceLocation CANNOT = Lines.SLEEP_GUARD_CANNOT;

    private ServerLevel level;
    private BlockPos bed;
    private UUID sleeper;
    private AABB box;
    private long until;
    private BlockPos pausedBed;
    private long pausedUntil;
    private final Set<UUID> offered = new HashSet<>();
    /** Монстры коробки, что были за эту охрану: в конце - с кем он дрался, и через крючок, и в обычной драке. */
    private final Map<UUID, Monster> seen = new HashMap<>();
    private double nearest;
    private int lastProgress;
    private final Parcel parcel = new Parcel();

    // --- Когда браться ---

    /** Попытка лечь приходит от загрузчика (Events.playerSleepAttempt; в 1.20.1 - forge/SleepGuardEvents). */
    public static void register() {
        Platform.get().events().playerSleepAttempt(SleepGuard::triedToSleep);
    }

    /**
     * Игрок пытается лечь (событие сна, пока никто не ответил отказом). Здесь повторены ванильные проверки до
     * монстров: не творческий режим, обычное измерение, кровать в досягаемости, ночь или гроза. Если монстры в коробке
     * есть, ваниль откажет «поблизости монстры» - и Боря рядом берётся их разогнать.
     */
    public static void triedToSleep(ServerPlayer player, BlockPos bed) {
        ServerLevel level = player.serverLevel();
        if (!BoryaSkills.sleepGuard() || player.isCreative() || player.isSpectator() || player.isSleeping() || !player.isAlive()
                || !level.dimensionType().natural() || level.isDay() || !reachable(player, level, bed)) {
            return;
        }
        List<Monster> monsters = monsters(level, bed, player);
        if (monsters.isEmpty()) {
            return;
        }
        BoryaEntity borya = Wheel.nearest2(player);
        SleepGuard job = borya == null ? null : borya.tasks().find(SleepGuard.class);
        if (job != null) {
            job.ask(borya, player, bed, monsters, "не дали лечь");
        }
    }

    private static boolean reachable(Player player, ServerLevel level, BlockPos bed) {
        BlockState state = level.getBlockState(bed);
        if (!(state.getBlock() instanceof BedBlock)) {
            return false;
        }
        Direction toOtherHalf = state.getValue(BedBlock.PART) == BedPart.HEAD
            ? state.getValue(BedBlock.FACING).getOpposite()
            : state.getValue(BedBlock.FACING);
        return near(player, bed) || near(player, bed.relative(toOtherHalf));
    }

    private static boolean near(Player player, BlockPos half) {
        Vec3 bottom = Vec3.atBottomCenterOf(half);
        return Math.abs(player.getX() - bottom.x) <= BED_REACH_SIDE && Math.abs(player.getY() - bottom.y) <= BED_REACH_UP
            && Math.abs(player.getZ() - bottom.z) <= BED_REACH_SIDE;
    }

    private static AABB box(BlockPos bed) {
        Vec3 bottom = Vec3.atBottomCenterOf(bed);
        return new AABB(bottom.x - BOX_SIDE, bottom.y - BOX_UP, bottom.z - BOX_SIDE, bottom.x + BOX_SIDE, bottom.y + BOX_UP, bottom.z + BOX_SIDE);
    }

    /** Монстры, из-за которых этому игроку нельзя лечь в эту кровать, - тот же запрос, что у ванили. */
    private static List<Monster> monsters(ServerLevel level, BlockPos bed, Player player) {
        return level.getEntitiesOfClass(Monster.class, box(bed), monster -> monster.isAlive() && monster.isPreventingPlayerRest(player));
    }

    /** Ночная проверка, пока Боря свободен: кто-то спит или стоит у кровати, а рядом монстры. */
    private void scan(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world3) || !world3.dimensionType().natural() || world3.isDay()) {
            return;
        }
        for (ServerPlayer player : world3.players()) {
            if (player.isCreative() || player.isSpectator() || !player.isAlive() || player.distanceTo(who) > BORYA_FAR + BOX_SIDE) {
                continue;
            }
            BlockPos bed = player.getSleepingPos().orElse(null);
            if (bed == null) {
                bed = bedNearby(world3, player);
            }
            if (bed == null) {
                continue;
            }
            List<Monster> monsters = monsters(world3, bed, player);
            if (!monsters.isEmpty()) {
                this.ask(who, player, bed, monsters, player.isSleeping() ? "спит, а рядом монстры" : "у кровати, а рядом монстры");
                return;
            }
        }
    }

    /** Изголовье кровати в {@link #NEAR_BED} блоках от игрока (по высоте - на блок выше и ниже ног). */
    private static BlockPos bedNearby(ServerLevel level, Player player) {
        BlockPos feet = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-NEAR_BED, -1, -NEAR_BED), feet.offset(NEAR_BED, 1, NEAR_BED))) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof BedBlock) {
                return state.getValue(BedBlock.PART) == BedPart.HEAD ? pos.immutable() : pos.relative(state.getValue(BedBlock.FACING)).immutable();
            }
        }
        return null;
    }

    private void ask(BoryaEntity who, ServerPlayer player, BlockPos bed, List<Monster> monsters, String why) {
        long now = player.serverLevel().getGameTime();
        if (this.bed != null) {
            if (this.level == player.serverLevel() && this.box.contains(Vec3.atBottomCenterOf(bed))) {
                this.until = now + LASTS;
            }
            return;
        }
        if (bed.equals(this.pausedBed) && now < this.pausedUntil) {
            return;
        }
        if (!(Fight.always || OpenSkills.fight()) || !who.isAlive() || who.perished() || who.isSleeping() || who.inFaint()
                || who.walled() != null || who.level() != player.serverLevel()
                || who.position().distanceTo(Vec3.atBottomCenterOf(bed)) > BORYA_FAR) {
            return;
        }
        this.level = player.serverLevel();
        this.bed = bed.immutable();
        this.sleeper = player.getUUID();
        this.box = box(bed);
        this.until = now + LASTS;
        this.offered.clear();
        this.seen.clear();
        this.see(monsters);
        McFriend.LOGGER.info("Боря: охрана сна — {} {} у кровати {}, монстров {} ({}), иду разгонять",
            player.getName().getString(), why, bed.toShortString(), monsters.size(), names(monsters));
        say(who, GO);
    }

    private static String names(List<? extends Mob> mobs) {
        List<String> names = new ArrayList<>();
        for (Mob mob : mobs) {
            names.add(mob.getName().getString());
        }
        return String.join(", ", names);
    }

    // --- Для драки ---

    /** Монстр из коробки, которого Боря видит и с которым может начать драку; {@code null} - нет такого или нет просьбы. */
    static Mob target(BoryaEntity who) {
        SleepGuard job = who.tasks().find(SleepGuard.class);
        if (job == null || job.bed == null || who.level() != job.level) {
            return null;
        }
        Player sleeper = job.level.getPlayerByUUID(job.sleeper);
        if (sleeper == null) {
            return null;
        }
        Mob best = null;
        double nearest = SEES * SEES;
        for (Monster monster : monsters(job.level, job.bed, sleeper)) {
            double distance = monster.distanceToSqr(who);
            if (distance <= nearest && who.hasLineOfSight(monster) && takes(who, monster)) {
                nearest = distance;
                best = monster;
            }
        }
        if (best != null) {
            job.offered.add(best.getUUID());
        }
        return best;
    }

    private void see(List<Monster> monsters) {
        for (Monster monster : monsters) {
            this.seen.putIfAbsent(monster.getUUID(), monster);
        }
    }

    // Драку часто берёт обычный Fight раньше крючка (монстр сам напал на него или на игрока): такие тоже в счёт -
    // по тому, что последним бил монстра он.
    private int foughtWith(BoryaEntity who) {
        int fought = 0;
        for (Monster monster : this.seen.values()) {
            if (this.offered.contains(monster.getUUID()) || monster.getLastHurtByMob() == who) {
                fought++;
            }
        }
        return fought;
    }

    /** Монстр, за которым Боря пошёл ради охраны сна, ушёл из коробки: дальше за ним не гнаться. */
    static boolean leftBox(BoryaEntity who, Mob mob) {
        SleepGuard job = who.tasks().find(SleepGuard.class);
        return job != null && job.box != null && job.offered.contains(mob.getUUID()) && !job.box.inflate(1.0).contains(mob.position());
    }

    private static boolean takes(BoryaEntity who, Mob mob) {
        return Fight.willTake(who, mob);
    }

    private static void say(BoryaEntity borya, ResourceLocation kind) {
        borya.said().forgets(kind);
        Remark.say2(borya, kind, null);
    }

    // --- Дело ---

    @Override
    public String name() {
        return "разгоняет монстров у кровати";
    }

    @Override
    public String doing() {
        return this.bed == null ? "" : this.bed.toShortString();
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public UUID doneFor(BoryaEntity who) {
        return this.bed == null ? null : this.sleeper;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (this.bed == null && BoryaSkills.sleepGuard() && who.tickCount % SCAN_EVERY == 0) {
            this.scan(who);
        }
        return this.bed != null && who.level() == this.level && who.isAlive() && !who.perished() && !who.isSleeping()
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
        if (this.bed == null || who.level() != this.level) {
            return;
        }
        long now = this.level.getGameTime();
        Player sleeper = this.level.getPlayerByUUID(this.sleeper);
        if (sleeper == null || now > this.until || this.level.isDay() || !BoryaSkills.sleepGuard()) {
            McFriend.LOGGER.info("Боря: охрана сна у {} — больше не нужна (игрока нет, утро или долго)", this.bed.toShortString());
            this.clear(PAUSE_DONE);
            return;
        }
        List<Monster> monsters = monsters(this.level, this.bed, sleeper);
        this.see(monsters);
        if (monsters.isEmpty()) {
            McFriend.LOGGER.info("Боря: охрана сна у {} — монстров не осталось, дрался с {}", this.bed.toShortString(), this.foughtWith(who));
            say(who, DONE);
            this.clear(PAUSE_DONE);
            return;
        }
        Monster next = null;
        double closest = Double.MAX_VALUE;
        for (Monster monster : monsters) {
            double distance = monster.distanceToSqr(who);
            if (distance < closest && takes(who, monster)) {
                closest = distance;
                next = monster;
            }
        }
        if (next == null) {
            McFriend.LOGGER.info("Боря: охрана сна у {} — с этими не справлюсь: {}", this.bed.toShortString(), names(monsters));
            say(who, CANNOT);
            this.clear(PAUSE_CANNOT);
            return;
        }

        double distance = Math.sqrt(closest);
        if (distance < this.nearest - 0.5) {
            this.nearest = distance;
            this.lastProgress = who.tickCount;
        }
        if (who.tickCount - this.lastProgress > STUCK) {
            McFriend.LOGGER.info("Боря: охрана сна у {} — не подойти к {} ({} бл)", this.bed.toShortString(), next.getName().getString(),
                Math.round(distance));
            say(who, CANNOT);
            this.clear(PAUSE_CANNOT);
            return;
        }
        if (distance <= SEES && who.hasLineOfSight(next)) {
            // Шёл к ним нарочно: заметил сразу, без долгого разглядывания, - драку дальше берёт Fight.
            who.enemy().noticed(next);
            Gaze.eye3(who, next);
        }
        this.parcel.toward(who, next.blockPosition(), next.position(), 2.0);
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
        return this.bed == null;
    }

    private void clear(int pause) {
        this.pausedBed = this.bed;
        this.pausedUntil = this.level == null ? 0L : this.level.getGameTime() + pause;
        this.bed = null;
        this.sleeper = null;
        this.seen.clear();
    }
}
