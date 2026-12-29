package net.donila.friend.task;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.donila.friend.McFriend;
import net.donila.friend.module.FriendModules;
import net.donila.friend.module.recovery.RecoveryTask;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.nodes.built.Built;

public final class Tasks {
    private static final int BROKEN_TICKS = 600;
    static final Set<String> OFF = Set.of("Поесть");
    private final List<Task> all;
    private final DeliverCarcass carcasses = new DeliverCarcass();
    private final DungeonLoot dungeonLoot = new DungeonLoot();
    private Task current;
    private Task pushesOut;
    private int broken;
    private final StuckGuard stuck = new StuckGuard();
    private final Idle boatIdle = new Idle(true, 50.0F);
    private int boatTalkIn = -1;
    private final ColonyVisit colonyVisit = new ColonyVisit();
    /** С какой просьбой из колеса ({@link #askMark}) он последний раз брался за дело. */
    private final Map<Task, Long> askTaken = new IdentityHashMap<>();

    private Tasks(List<Task> tasks) {
        this.all = new ArrayList<>(tasks);
        this.all.add(0, this.carcasses);
        this.all.add(this.dungeonLoot);
        this.all.sort(Comparator.comparingInt(Task::rank).reversed());
    }

    public static void registerIntegrations() {
        FogRetreat.register();
    }

    public static Tasks forBorya(HomeBuilding building, HomeRepair repair) {
        List<Task> tasks = new ArrayList<>(
            List.of(
                new Fallen(),
                new Faint(),
                new GoesOut(),
                new Fight(),
                new Foe(),
                new WalledIn(),
                new IntoPortal(),
                new GoToBlock(),
                new SleepGuard(),
                new LeadHome(),
                new RecoveryTask(),
                new MinePrep(),
                repair,
                building,
                new PitFill(),
                new Unload(),
                new SavesThings(),
                new WalkHome(),
                new FogRetreat(),
                new LearnsToDig(),
                new PickaxeGrief(),
                new NewPickaxe(),
                new OreForYou(),
                new AfterSleep(),
                new GivesWay(),
                new Flower(),
                new ShowsOre(),
                new PicksUpOre(),
                new Mines(),
                new Listens(),
                new GivesOre(),
                new LooksOver(),
                new PlaysWithCrystals(),
                new Berries(),
                new HoldsFish(),
                new ForGift(),
                new Received(),
                new BringBack(),
                new Tool(),
                new HoldsValuable(),
                new Eat(),
                new AsksForPiece(),
                new AsksIntoMine(),
                new AsksByDay(),
                new AsksByNight(),
                new Follow(),
                new Boom(),
                new Ashore(),
                new Fear(),
                new Sleep(),
                new Pickup(),
                new BedCarry(),
                new Grumble(),
                new Tell(),
                new Hide(),
                new Wood(),
                new MineOrderTask(),
                new CraftOrderTask(),
                new HimselfIntoMine(),
                new Afar(),
                new Dismantle(),
                new Unloading(),
                new OreIntoChest(),
                new ForSaplings(),
                new PlantsGrove(),
                new SaplingsIntoChest(),
                new Cooking(),
                new Farming(),
                new Husbandry(),
                new HouseWalk(),
                new DigsStone(),
                new Blocks(),
                new MakesThings(),
                new LeavesCoil(),
                new Fishing(),
                new HomeIdle(),
                new AtEntrance(),
                new NothingToDo()
            )
        );

        for (Task drawn : Built.all()) {
            if (!OFF.contains(drawn.name())) {
                tasks.add(drawn);
            }
        }

        return new Tasks(tasks);
    }

    public boolean withoutDoes() {
        return this.current == null
            || this.current instanceof Follow
            || this.current instanceof NothingToDo
            || this.current instanceof HomeIdle
            || this.current instanceof AtEntrance
            || this.current instanceof Blocks;
    }

    public boolean standsBehindByYou(BoryaEntity who) {
        return this.current instanceof Follow behind && behind.standsNearby(who);
    }

    public boolean leadInTunnel(BoryaEntity who) {
        return this.current instanceof Follow behind && behind.leadInTunnel(who);
    }

    public boolean behindByYou() {
        return this.current instanceof Follow;
    }

    public boolean reservesCarcass(net.minecraft.world.item.ItemStack stack) {
        return this.carcasses.reserves(stack);
    }

    public void saveCarcasses(net.minecraft.nbt.CompoundTag tag) {
        this.carcasses.save(tag);
    }

    public void loadCarcasses(net.minecraft.nbt.CompoundTag tag) {
        this.carcasses.load(tag);
    }

    public DungeonLoot dungeonLoot() {
        return this.dungeonLoot;
    }

    public Player boatCompanion() {
        return this.current instanceof Follow follow ? follow.boatCompanion() : null;
    }

    /** Дело этого вида из списка Бори (у каждого вида одно), например чтобы колесо отдало ему просьбу. */
    public <T extends Task> T find(Class<T> kind) {
        for (Task task : this.all) {
            if (kind.isInstance(task)) {
                return kind.cast(task);
            }
        }
        return null;
    }

    public Task current() {
        return this.current;
    }

    /** Все его дела, для чтения. */
    List<Task> all() {
        return this.all;
    }

    public Task pushesOut() {
        return this.pushesOut;
    }

    public String fromWhere() {
        if (this.current == null) {
            return null;
        }

        String where = this.current.fromWhere();
        return where != null ? where : this.current.getClass().getSimpleName() + ".claims";
    }

    public String now() {
        if (this.current == null) {
            return "—";
        }

        String doing = this.current.doing();
        return doing.isEmpty() ? this.current.name() : this.current.name() + " · " + doing;
    }

    public void tick(BoryaEntity who) {
        this.watches(who);
        if (this.broken > 0) {
            this.broken--;
        } else {
            try {
                Colonies.arrive(who);
                Colonies.judgeFor(who, this.current);
                if (FriendModules.ridingWithPlayer(who)) {
                    this.stepInBoat(who);
                } else {
                    this.boatTalkIn = -1;
                    this.step(who);
                }
            } catch (RuntimeException fault) {
                this.fault(who, fault);
            }
        }
    }

    /** Полминуты на одном месте, хотя хочет идти: одна строка в лог сервера, само дело не трогаем. */
    private void watches(BoryaEntity who) {
        boolean walks = who.goalsMove() != null && !who.isPassenger() && !who.isSleeping() && !who.inFaint()
            && !who.getsOut();
        if (!this.stuck.stuck(who.getX(), who.getY(), who.getZ(), walks) || !(who.level() instanceof ServerLevel world)) {
            return;
        }
        BlockPos ahead = who.blockPosition().relative(who.getDirection());
        McFriend.LOGGER.warn("Боря: застрял - {} с на одном месте, хотя идёт: {} в {}, дело «{}», цель {}, впереди {} / {}",
            new Object[]{StuckGuard.LONG / 20, who.blockPosition().toShortString(), world.dimension().location(),
                this.current == null ? "без дела" : this.current.name(), who.goalsMove().toShortString(),
                blockName(world, ahead), blockName(world, ahead.above())});
    }

    private static String blockName(ServerLevel world, BlockPos cell) {
        return BuiltInRegistries.BLOCK.getKey(world.getBlockState(cell).getBlock()).toString();
    }

    private void stepInBoat(BoryaEntity who) {
        if (this.boatTalkIn < 0) {
            this.boatIdle.halt();
            this.boatTalkIn = 40;
        }
        if (this.current instanceof Eat && ((Eat)this.current).eatingInPlace()) {
            if (this.current.done(who)) {
                this.drop(who, "закончил есть в лодке", false);
            } else {
                ((Eat)this.current).eatInPlace(who);
            }
            return;
        }

        this.drop(who, "едет в лодке", true);
        for (Task task : this.all) {
            if (task instanceof Eat && task.claims(who)) {
                this.current = task;
                task.begin(who);
                ((Eat)task).eatInPlace(who);
                return;
            }
        }

        if (who.inFaint() || who.isSleeping() || who.bubble().say()) return;
        this.boatIdle.tick(who, false);
        if (--this.boatTalkIn > 0) return;

        this.boatTalkIn = 20;
        if (!who.angry() && !who.enemy().alert()
                && who.getVehicle() != null
                && who.getVehicle().getPassengers().stream().anyMatch(passenger -> passenger instanceof Player)
                && Remark.say2(who, Lines.THOUGHT, null)) {
            this.boatTalkIn = 3600;
        }
    }

    private void step(BoryaEntity who) {
        boolean orderClosed = Colonies.orderClosed(who);
        if (orderClosed || Colonies.closed(who, who.blockPosition())) {
            this.insideClosedColony(who, orderClosed);
        }

        if (who.ordered()) {
            this.drop(who, "приказ человека", true);
        } else if (who.fleeing()) {
            this.drop(who, "жар — отходит", true);
        } else if (who.getsOut()) {
            this.drop(who, "застрял — выбирается", true);
        } else {
            Task ended = null;
            if (this.current != null && this.current.done(who)) {
                ended = this.current;
                this.drop(who, "кончилось само", false);
                who.freed();
            } else if (this.current != null && !Colonies.allows(who, this.current)
                && !Colonies.worksOutside(who, this.current)) {
                this.drop(who, "зашёл в чужую колонию", true);
                this.colonyVisit.dropped(who.level().getGameTime());
            }

            for (Task task : this.all) {
                if (this.current != null && task.rank() <= this.current.rank()) {
                    if (task.rank() < this.current.rank()) {
                        break;
                    }

                    // Того же ранга - только свежая просьба игрока из колеса (грядки, звери) вместо его обычного дела.
                    if (task == this.current || !yieldsToAsk(this.current) || !this.freshAsk(who, task)) {
                        continue;
                    }
                }

                if (task != ended && NetherTrip.allows(who, task) && Colonies.claims(who, task)) {
                    if (this.current != null && this.current.hold2(who) && task.rank() < 60) {
                        break;
                    }

                    this.pushesOut = task;
                    boolean asked = this.current != null && task.rank() == this.current.rank();

                    try {
                        this.drop(who, (asked ? "просьба из колеса «" : "важнее «") + task.name() + "»", true);
                    } finally {
                        this.pushesOut = null;
                    }

                    this.current = task;
                    Colonies.judgeFor(who, task);
                    // Просьба, с которой он взялся за дело, уже не свежая: второй раз она дело не сменит.
                    this.askTaken.put(task, askMark(who, task));
                    McFriend.LOGGER.info("Боря: взялся за «{}»", task.name());
                    task.begin(who);
                    break;
                }
            }

            if (this.current != null) {
                this.current.tick(who);
            }
        }
    }

    /**
     * Его обычные дела ранга 2 у дома: просьба игрока из колеса того же ранга их сменяет (иначе «Покорми зверей» во
     * время грядок или готовки молча пропадала через минуту). Поручения (заказы, дрова, шахта) и укрытие - нет.
     */
    private static boolean yieldsToAsk(Task task) {
        return task instanceof Farming || task instanceof Husbandry || task instanceof Cooking || task instanceof HouseWalk;
    }

    // Метка просьбы из колеса к этому делу (до какого тика она в силе), 0 - просьбы нет.
    private static long askMark(BoryaEntity who, Task task) {
        if (task instanceof Farming) {
            return who.askedBedMark();
        } else if (task instanceof Husbandry) {
            return who.askedBeastMark();
        } else {
            return 0L;
        }
    }

    // Просьба есть и он ещё не брался с ней за это дело.
    private boolean freshAsk(BoryaEntity who, Task task) {
        long mark = askMark(who, task);
        return mark != 0L && mark != this.askTaken.getOrDefault(task, 0L);
    }

    public void interrupted(BoryaEntity who, String why) {
        try {
            this.drop(who, why, true);
        } catch (RuntimeException fault) {
            this.fault(who, fault);
        }
    }

    /**
     * Почему бросил работу или не берётся за заказ (orderClosed): колония не даёт. Раз за заход и только при игроке
     * рядом.
     */
    private void insideClosedColony(BoryaEntity who, boolean orderClosed) {
        long now = who.level().getGameTime();
        this.colonyVisit.inside(now, Colonies.orderGiver(who));
        // За игроком, в бою и по другим важным делам заказ и так ждёт: колония тут ни при чём.
        boolean orderWaits = orderClosed
            && (this.current == null || this.current.rank() < Follow.RANK && Colonies.allows(who, this.current));
        if (who.tickCount % 10 == 0 && this.colonyVisit.shouldTell(now, orderWaits)
            && !who.bubble().say() && !who.isSleeping() && !who.inFaint()
            && who.level().getNearestPlayer(who, 16.0) != null && Remark.say2(who, Lines.COLONY_CLOSED, null)) {
            this.colonyVisit.tell();
        }
    }

    private void drop(BoryaEntity who, String why, boolean interrupted) {
        if (this.current != null) {
            Task was = this.current;
            this.current = null;
            McFriend.LOGGER.info("Боря: бросил «{}» — {}", was.name(), why);
            if (interrupted && (!(was instanceof Foe) || !(this.pushesOut instanceof Fight))) {
                who.bubble().breakOff(was);
            }

            was.end(who);
            Colonies.judgeFor(who, null);
        }
    }

    private void fault(BoryaEntity who, RuntimeException fault) {
        Task was = this.current;
        this.current = null;
        this.broken = 600;
        McFriend.LOGGER.error("Боря: ДЕЛО УПАЛО{} — дела стоят {} с", new Object[]{was == null ? "" : " в «" + was.name() + "»", 30, fault});
        if (was != null) {
            who.bubble().breakOff(was);

            try {
                was.end(who);
            } catch (RuntimeException again) {
                McFriend.LOGGER.error("Боря: и убрать за делом не вышло", again);
            }
        }
    }
}
