package net.donila.friend.task;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.PlayerLanguage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.AABB;

public final class IronStock {
    static final int COUNTS = 20;
    static final int RETURN_WAIT = 200;
    static final long POUTS = 1200L;
    private IronThings.Spread spread = new IronThings.Spread();
    private long spreadIn = -4611686018427387904L;
    private int inWindow;
    private boolean asked2;
    private int askedNeed;
    private boolean askedStone2;
    private BlockPos furnace;
    private boolean street;
    boolean placesFurnace;
    private BlockPos smelter2;
    private int lockedTicks;
    private int placed;
    private int tookAway;
    private int foreign;
    private Item fuel = Items.AIR;
    private int wasOre = -1;
    private int wasIngot;
    private int wasFuel;
    // Сколько ещё горел огонь и когда это прочитано. Чтение дорогое (вся печка в NBT): только когда топливо изменилось.
    private int wasBurns;
    private long wasBurnsIn;
    private Item wasFuel2 = Items.AIR;
    private boolean willSayFurnace;
    private int debt;
    private IronStock.What debtWhat = IronStock.What.INGOT;
    private UUID debtWho;
    private Item debtThing = Items.AIR;
    private int fuelTookAway;
    private UUID fuelWho;
    private BlockPos broke;
    private boolean brokeOwn;
    private UUID brokeWho;
    private int withGround;
    private int withGroundFuel;
    private int withGroundWas;
    private long sawTo = Long.MIN_VALUE;
    // Огонь погас, топить нечем: до какого тика к печке не подходить и что он тогда видел. Не сохраняется.
    private long deadTo = -1L;
    private DeadFurnace.Seen deadSeen;
    // У какой печки и мог ли он тогда распилить бревно на топливо (доскам есть место в мешке).
    private BlockPos deadWhere;
    private boolean deadSaws;

    public IronThings.Spread spread(BoryaEntity who, ServerLevel world3) {
        long now2 = world3.getGameTime();
        if (now2 - this.spreadIn >= 20L || now2 < this.spreadIn) {
            this.spreadIn = now2;
            this.spread = IronThings.countUp(who, world3);
        }

        return this.spread;
    }

    public void recount() {
        this.spreadIn = -4611686018427387904L;
    }

    public boolean needIron() {
        return this.spread.need > 0;
    }

    public int inWindow() {
        return this.inWindow;
    }

    boolean asked2() {
        return this.asked2 && this.spread.need <= this.askedNeed;
    }

    void asked() {
        this.asked2 = true;
        this.askedNeed = this.spread.need;
    }

    boolean askedStone2() {
        return this.askedStone2;
    }

    void askedStone() {
        this.askedStone2 = true;
    }

    boolean stoneOnPrepFurnace(BoryaEntity who, ServerLevel world3, BoryaEntity.PickedUp p) {
        if (!this.askedStone2 || p == null || p.offFrom() == null || !WoodenThings.stone2(p.what()) || Furnace.inSack(who)) {
            return false;
        }

        if (WoodStock.stoneNotGrip(who, p, who.stockTree().need2())) {
            return false;
        }

        int atOnce = 0;

        for (BoryaEntity.PickedUp d3 : who.picksUp()) {
            if (d3.whenName() == p.whenName() && d3.offFrom() != null && WoodenThings.stone2(d3.what())) {
                atOnce += d3.what().getCount();
            }
        }

        return Math.max(0, WoodenThings.stoneByHim(who) - atOnce) < 8 && this.furnaceDoes(who, world3);
    }

    private boolean furnaceDoes(BoryaEntity who, ServerLevel world3) {
        HomeMemory.Home home = who.home().home();
        return home == null || Furnace.waits(who, world3)
            ? false
            : MakesThings.smelter3(IronThings.countUp(who, world3)) > 0 && Furnace.choice(who, world3, BlockPos.containing(home.x(), home.lower(), home.z())) == null;
    }

    public BlockPos furnace() {
        return this.furnace;
    }

    void furnace(BlockPos where, boolean onPrepStreet) {
        this.furnace = where == null ? null : where.immutable();
        this.street = where != null && onPrepStreet;
    }

    boolean street() {
        return this.furnace != null && this.street;
    }

    public BlockPos smelter2() {
        return this.smelter2;
    }

    public int myInFurnace() {
        return this.smelter2 == null ? 0 : Math.max(0, this.placed - this.tookAway);
    }

    boolean willSayFurnace() {
        return this.willSayFurnace;
    }

    void willSayFurnace(boolean yes) {
        this.willSayFurnace = yes;
    }

    void began2(ServerLevel world3, BlockPos where) {
        this.smelter2 = where.immutable();
        this.lockedTicks = 0;
        this.placed = 0;
        this.tookAway = 0;
        this.foreign = 0;
        this.willSayFurnace = false;
        this.fuelTookAway = 0;
        this.deadTo = -1L;
        this.tookOff(world3);
        McFriend.LOGGER.info("Боря: железо — плавлю в печке {}", where.toShortString());
    }

    void placedOre(ServerLevel world3, int howMany) {
        this.placed += howMany;
        this.tookOff(world3);
        this.recount();
    }

    void placedFuel(ServerLevel world3, Item what) {
        this.fuel = what;
        this.tookOff(world3);
    }

    void tookAwayIngot(ServerLevel world3, int howMany) {
        this.tookAway += howMany;
        this.tookOff(world3);
        this.recount();
        if (this.myInFurnace() <= 0 && this.debt <= 0) {
            this.ended();
        }
    }

    void ended() {
        if (this.smelter2 != null) {
            McFriend.LOGGER
                .info("Боря: железо — плавка в {} кончена (положил {}, забрал {})", new Object[]{this.smelter2.toShortString(), this.placed, this.tookAway});
        }

        this.smelter2 = null;
        this.lockedTicks = 0;
        this.placed = 0;
        this.tookAway = 0;
        this.foreign = 0;
        this.wasOre = -1;
        this.willSayFurnace = false;
        this.fuelTookAway = 0;
        this.deadTo = -1L;
        this.recount();
    }

    /** У печки сейчас делать нечего: 5 минут не подходить, если ничего не изменится (DeadFurnace.retry). */
    void pauseDead(BoryaEntity who, ServerLevel world3) {
        if (this.smelter2 != null) {
            this.pauseDead(who, world3, this.smelter2);
        }
    }

    // То же и у печки where, в которую он ничего не положил: топить нечем, плавка не началась.
    void pauseDead(BoryaEntity who, ServerLevel world3, BlockPos where) {
        Container furnace2 = Furnace.there(world3, where);
        if (furnace2 != null) {
            this.deadWhere = where.immutable();
            this.deadTo = world3.getGameTime() + DeadFurnace.PAUSE;
            this.deadSeen = this.seen(who, world3, furnace2, null);
            this.deadSaws = Furnace.sawsFuel(who, world3);
        }
    }

    // noRoad - сундук, до которого недавно не дошёл (MakesThings): топливо в нём не считать, он за ним не пойдёт.
    boolean deadWaits(BoryaEntity who, ServerLevel world3, BlockPos noRoad) {
        // Незагруженный чанк печки не грузить: свою плавку там ждёт Furnace.waits.
        if (this.deadTo < 0L || !world3.isLoaded(this.deadWhere)) {
            return false;
        }

        Container furnace2 = Furnace.there(world3, this.deadWhere);
        if (furnace2 == null) {
            return false;
        }

        if (world3.getGameTime() < this.deadTo) {
            DeadFurnace.Seen now = this.seen(who, world3, furnace2, noRoad);
            boolean sawsNow = !this.deadSaws && Furnace.sawsFuel(who, world3);
            if (!DeadFurnace.retry(this.deadSeen, now) && !DeadFurnace.sawsAgain(now, sawsNow)) {
                return true;
            }
        }

        this.deadTo = -1L;
        return false;
    }

    private DeadFurnace.Seen seen(BoryaEntity who, ServerLevel world3, Container furnace2, BlockPos noRoad) {
        ItemStack firebox = furnace2.getItem(Furnace.FUEL);
        int ingots = Furnace.ingot(furnace2);
        boolean fuelFits = Furnace.fuelFits(furnace2);
        return new DeadFurnace.Seen(
            BuiltInRegistries.ITEM.getKey(firebox.getItem()).toString(),
            firebox.getCount(),
            Furnace.ore(furnace2),
            ingots,
            Math.min(ingots, this.myInFurnace()),
            Furnace.fire(world3, furnace2) > 0,
            fuelFits,
            IronThings.cornerByHim(who) + Furnace.woodFuel(who),
            fuelFits && fuelInChest(who, world3, noRoad),
            Furnace.bagTakesIngot(who)
        );
    }

    private static boolean fuelInChest(BoryaEntity who, ServerLevel world3, BlockPos noRoad) {
        return who.bag() instanceof BoryaSack sack
            && WoodenThings.chestWith(who, world3, s -> Furnace.fuel(s) && sack.canAddItem(s), noRoad) != null;
    }

    /** Его руда в погасшей печке, которую можно разжечь: топливо на неё из мешка в сундук не уносить. */
    int coldOre(ServerLevel world3) {
        if (this.myInFurnace() <= 0 || this.deadTo >= 0L || !OtherWorld.top(world3) || !world3.isLoaded(this.smelter2)) {
            return 0;
        }

        Container furnace2 = Furnace.there(world3, this.smelter2);
        return furnace2 != null && Furnace.fire(world3, furnace2) <= 0 && Furnace.fuelFits(furnace2) ? Furnace.ore(furnace2) : 0;
    }

    // Записано, что в печке его железо, а там пусто: плавку забыть. Сперва track - вдруг это только что забрал игрок.
    private void forgetEmpty(BoryaEntity who, ServerLevel world3) {
        this.track(who, world3);
        Container furnace2 = this.smelter2 == null ? null : Furnace.there(world3, this.smelter2);
        if (furnace2 != null && this.debt <= 0 && Furnace.ore(furnace2) <= 0 && Furnace.ingot(furnace2) <= 0) {
            McFriend.LOGGER.info("Боря: железо — печка {} пустая, моего в ней нет", this.smelter2.toShortString());
            this.ended();
        }
    }

    private void tookOff(ServerLevel world3) {
        Container furnace2 = this.smelter2 == null ? null : Furnace.look(world3, this.smelter2);
        if (furnace2 == null) {
            this.wasOre = -1;
        } else {
            this.wasOre = Furnace.ore(furnace2);
            this.wasIngot = Furnace.ingot(furnace2);
            this.wasFuel = furnace2.getItem(1).getCount();
            this.wasFuel2 = furnace2.getItem(1).getItem();
            this.wasBurns = Furnace.burns(world3, furnace2);
            this.wasBurnsIn = world3.getGameTime();
        }
    }

    /**
     * Сколько топлива забрали. elapsed тиков назад огня было wasBurns, и прежний огонь к этому времени догорел до
     * остатка; горит дольше - печка сама зажгла одну штуку. Сколько штука горит, не важно: у печек модов она горит не
     * столько, сколько в ванильной. fireUnknown - печка горит, а сколько ещё, не говорит: одну штуку считаем сгоревшей.
     */
    static int fuelTaken(int wasFuel, int fuel, int wasBurns, long elapsed, int burns, boolean fireUnknown) {
        long oldFire = Math.max(0L, wasBurns - elapsed);
        int lit = fireUnknown || burns > oldFire + 2 ? 1 : 0;
        return Math.max(0, wasFuel - fuel - lit);
    }

    public int debt() {
        return this.debt;
    }

    IronStock.What debtWhat() {
        return this.debtWhat;
    }

    Player debt2(ServerLevel world3) {
        return this.debtWho == null ? null : world3.getPlayerByUUID(this.debtWho);
    }

    ResourceLocation phraseReturn() {
        return switch (this.debtWhat) {
            case INGOT -> Lines.FURNACE_RETURN_INGOT;
            case ORE -> Lines.FURNACE_RETURN_ORE;
            case FUEL -> Lines.FURNACE_RETURN_FUEL;
        };
    }

    private boolean approachDebt(ItemStack s) {
        return this.debtWhat != IronStock.What.FUEL ? IronThings.iron(s) : s.is(this.debtThing) || AbstractFurnaceBlockEntity.isFuel(s);
    }

    int fuelTookAway() {
        return this.fuelTookAway;
    }

    void fuelSlippedUnder() {
        this.fuelTookAway = 0;
    }

    void debtBehindFuel() {
        if (this.fuelTookAway > 0 && this.fuelWho != null) {
            this.debt = this.fuelTookAway;
            this.debtWhat = IronStock.What.FUEL;
            this.debtWho = this.fuelWho;
            this.debtThing = this.wasFuel2 != Items.AIR ? this.wasFuel2 : this.fuel;
            this.fuelTookAway = 0;
            McFriend.LOGGER.info("Боря: железо — топить нечем, прошу вернуть топливо: {} шт.", this.debt);
        }
    }

    BlockPos broke() {
        return this.broke;
    }

    Player brokeWho(ServerLevel world3) {
        return this.brokeWho == null ? null : world3.getPlayerByUUID(this.brokeWho);
    }

    void brokeForgets() {
        this.broke = null;
        this.withGround = 0;
        this.withGroundFuel = 0;
        this.brokeWho = null;
    }

    private void furnaceBroke(BoryaEntity who, ServerLevel world3) {
        this.broke = this.smelter2;
        this.withGroundWas = IronThings.ingotByHim(who) + IronThings.rawByHim(who);
        this.brokeOwn = this.smelter2.equals(this.furnace);
        this.withGround = this.myInFurnace();
        this.withGroundFuel = Math.max(0, this.wasFuel);
        this.brokeWho = Furnace.whoBroke(world3, this.smelter2);
        if (this.brokeOwn) {
            this.furnace = null;
        }

        McFriend.LOGGER
            .info(
                "Боря: железо — печки {} больше нет ({}), моего было: железа {}, топлива {}; сломал {}",
                new Object[]{
                    this.smelter2.toShortString(),
                    this.brokeOwn ? "моя" : "не моя",
                    this.withGround,
                    this.withGroundFuel,
                    this.brokeWho == null ? "не игрок" : "игрок"
                }
            );
        Item than = this.wasFuel2;
        this.ended();
        this.wasFuel2 = than;
    }

    void underBackWithGround(BoryaEntity who, ServerLevel world3) {
        if (this.broke != null) {
            List<ItemEntity> lying = world3.getEntitiesOfClass(ItemEntity.class, new AABB(this.broke).inflate(5.0), Entity::isAlive);
            int self = Math.max(0, IronThings.ingotByHim(who) + IronThings.rawByHim(who) - this.withGroundWas);
            int iron = Math.max(0, this.withGround - self);
            int fuel = this.withGroundFuel;
            boolean furnace = false;

            for (ItemEntity e : lying) {
                ItemStack s = e.getItem();
                int take2 = 0;
                if (iron > 0 && IronThings.iron(s)) {
                    take2 = Math.min(iron, s.getCount());
                } else if (fuel > 0 && this.wasFuel2 != Items.AIR && s.is(this.wasFuel2)) {
                    take2 = Math.min(fuel, s.getCount());
                } else if (this.brokeOwn && !furnace && s.is(Items.FURNACE)) {
                    take2 = 1;
                }

                if (take2 > 0) {
                    ItemStack take = s.split(take2);
                    ItemStack remainder = who.stow(take.copy());
                    int lay = take2 - remainder.getCount();
                    if (!remainder.isEmpty()) {
                        s.grow(remainder.getCount());
                    }

                    if (IronThings.iron(take)) {
                        iron -= lay;
                    } else if (take.is(Items.FURNACE)) {
                        furnace = lay > 0;
                    } else {
                        fuel -= lay;
                    }

                    if (s.isEmpty()) {
                        e.discard();
                    } else {
                        e.setItem(s);
                    }
                }
            }

            McFriend.LOGGER
                .info(
                    "Боря: железо — подобрал у сломанной печки: железа {} из {} (сам по дороге {}), топлива {} из {}, печку {}",
                    new Object[]{this.withGround - iron, this.withGround, self, this.withGroundFuel - fuel, this.withGroundFuel, furnace}
                );
            Player who2 = this.brokeWho(world3);
            if (iron > 0 && who2 != null && who2.isAlive()) {
                this.debt = iron;
                this.debtWhat = IronStock.What.ORE;
                this.debtWho = who2.getUUID();
                this.debtThing = Items.RAW_IRON;
                McFriend.LOGGER.info("Боря: железо — {} моего железа с земли подобрал ты: прошу вернуть", iron);
            }

            if (this.brokeOwn && Furnace.inSack(who)) {
                BlockPos whereTo = WoodenThings.maySetDown(world3, who, this.broke) ? this.broke : WoodenThings.whereSetDown(world3, who, this.broke);
                if (whereTo != null && Furnace.setDown2(who, world3, whereTo)) {
                    this.furnace = whereTo.immutable();
                    McFriend.LOGGER.info("Боря: железо — поставил свою печку снова {}", whereTo.toShortString());
                }
            }

            this.brokeForgets();
            this.recount();
        }
    }

    /**
     * Сколько слитков он получает: только за железо, которое на деле взял из печки и у игрока. За весь долг нельзя:
     * убранное игроком в сундук осталось бы и там, и у него.
     */
    static int compensation(IronStock.What debtWhat, int fromFurnace, int tookAway) {
        return fromFurnace + (debtWhat == IronStock.What.FUEL ? 0 : tookAway);
    }

    /** Отнятые вещи, которые он оставляет себе: только топливо, за железо он получает слитки (compensation). */
    static List<ItemStack> keeps(IronStock.What debtWhat, List<ItemStack> took) {
        return debtWhat == IronStock.What.FUEL ? took : List.of();
    }

    void punish(BoryaEntity who, ServerLevel world3, ServerPlayer who2) {
        List<ItemStack> took = who2 == null ? List.of() : Furnace.tookFrom(who2, this.debtWhat, this.debtThing, this.debt);
        int tookAway = took.stream().mapToInt(ItemStack::getCount).sum();
        // Из запертой печки взять нельзя: своё в ней он помнит дальше, а слитков за него не получает.
        boolean waits = Furnace.waits(who, world3);
        int my2 = waits ? 0 : this.myInFurnace();
        int fromFurnace = this.smelter2 != null && my2 > 0 ? Furnace.byTakeMy(world3, this.smelter2, my2) : 0;
        int ingot = compensation(this.debtWhat, fromFurnace, tookAway);

        McFriend.LOGGER
            .info(
                "Боря: железо — не вернул: долг {} {}, отнял у тебя {}, беру всё сплавленное: {} слитков",
                new Object[]{this.debt, this.debtWhat, tookAway, ingot}
            );
        for (ItemStack own : keeps(this.debtWhat, took)) {
            ItemStack remainder = who.stow(own);
            if (!remainder.isEmpty()) {
                who.spawnAtLocation(remainder);
            }
        }

        int remained = ingot;

        while (remained > 0) {
            int n = Math.min(remained, 64);
            ItemStack remainder = who.stow(new ItemStack(Items.IRON_INGOT, n));
            if (!remainder.isEmpty()) {
                who.spawnAtLocation(remainder);
            }

            remained -= n;
        }

        this.debt = 0;
        this.debtWho = null;
        if (!waits) {
            this.ended();
        }

        if (who2 != null) {
            who2.displayClientMessage(Component.translatable("mcfriend.furnace.jerk"), false);
            long to = world3.getGameTime() + 1200L;
            who.pouts(who2, to);
            who.hurtBehindFurnace(to);
        }
    }

    public boolean asked3(BoryaEntity who, ItemStack s) {
        return this.debt > 0 && this.approachDebt(s)
            ? true
            : IronThings.makes() && IronThings.iron(s) && this.spread.need > this.spread.ingot + this.spread.raw + this.spread.inFurnace;
    }

    private void pickedUp(BoryaEntity who, ServerLevel world3, List<BoryaEntity.PickedUp> newOne) {
        int far2 = 0;
        Player who2 = null;
        BoryaEntity.PickedUp stone2 = null;

        for (BoryaEntity.PickedUp p : newOne) {
            ItemStack what = p.what();
            if (p.offFrom() != null) {
                if (this.debt > 0 && this.debtWho != null && this.debtWho.equals(p.offFrom().getUUID()) && this.approachDebt(what)) {
                    int n = Math.min(this.debt, what.getCount());
                    this.debt -= n;
                    this.recount();
                    McFriend.LOGGER.info("Боря: железо — ты вернул броском {} {}, долг теперь {}", new Object[]{n, what.getItem(), this.debt});
                } else if (IronThings.makes() && IronThings.iron(what)) {
                    far2 += what.getCount();
                    who2 = p.offFrom();
                } else if (WoodenThings.stone2(what)) {
                    stone2 = p;
                }
            }
        }

        if (stone2 != null && this.stoneOnPrepFurnace(who, world3, stone2)) {
            boolean FEW = WoodenThings.stoneByHim(who) < 8;
            who.answer2(FEW ? Lines.FURNACE_STONE_FEW : Lines.FURNACE_STONE_THANKS, stone2.offFrom());
            McFriend.LOGGER
                .info(
                    "Боря: железо — ты дал булыжника на печку, у него теперь {} из {}, он просил: {}",
                    new Object[]{WoodenThings.stoneByHim(who), 8, FEW ? "спасибо, но мало" : "спасибо"}
                );
        }

        if (far2 > 0) {
            IronThings.Spread r2 = IronThings.countUp(who, world3);
            int was = Math.max(0, r2.all2() - far2);
            if (was < r2.need) {
                who.answer2(this.asked2 ? Lines.IRON_THANKS : Lines.IRON_WITHOUT_REQUEST_WORD, who2);
            }

            this.recount();
            McFriend.LOGGER
                .info("Боря: железо — ты дал железа {}, было {}, нужно {}, {}", new Object[]{far2, was, r2.need, this.asked2 ? "он просил" : "он не просил"});
        }
    }

    public void tick(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3) {
            BoryaEntity.PickedUp last = who.pickedUp();
            if (last != null && last.whenName() > this.sawTo) {
                List<BoryaEntity.PickedUp> newOne = new ArrayList<>();

                for (BoryaEntity.PickedUp p : who.picksUp()) {
                    if (p.whenName() > this.sawTo) {
                        newOne.add(p);
                    }
                }

                this.sawTo = last.whenName();
                this.pickedUp(who, world3, newOne);
            }

            if (who.tickCount % 20 == 0) {
                IronThings.Spread r2 = this.spread(who, world3);
                this.inWindow = IronThings.mask(r2);
                if (r2.notGrip() <= 0) {
                    this.asked2 = false;
                }

                if (WoodenThings.stoneByHim(who) >= 8 || Furnace.inSack(who)) {
                    this.askedStone2 = false;
                }
            }

            this.track(who, world3);
            if (who.tickCount % COUNTS == 0) {
                this.waitSmelter(who, world3, COUNTS);
            }
        }
    }

    void check(BoryaEntity who, ServerLevel world3) {
        this.track(who, world3);
    }

    // Главный дом, а не времянка: пока он ночует во времянке, плавка в печке дома не забывается.
    private static HomeMemory.Home mainHome(BoryaEntity who) {
        HomeMemory memory = who.home();
        return memory.primaryHome() != null ? memory.primaryHome() : memory.temporaryHome();
    }

    /**
     * Он дома, а печка далеко от дома (SmelterWait.leftBehind). Без дома - никогда, и пока его дом сейчас - времянка
     * (HomeMemory.home: она рядом и ближе главного дома) - тоже.
     */
    static boolean leftBehind(BoryaEntity who, BlockPos furnace) {
        HomeMemory.Home home = mainHome(who);
        if (home == null || who.home().home() != home) {
            return false;
        }

        double furnaceX = furnace.getX() + 0.5;
        double furnaceZ = furnace.getZ() + 0.5;
        return SmelterWait.leftBehind(
            Math.hypot(who.getX() - home.x(), who.getZ() - home.z()),
            Math.hypot(who.getX() - furnaceX, who.getZ() - furnaceZ),
            Math.hypot(furnaceX - home.x(), furnaceZ - home.z())
        );
    }

    // Печка плавки заперта или далеко: ждать её или забыть (SmelterWait). Долг игрока при этом остаётся: его он и так
    // просит у самого игрока, печка для этого не нужна. passed - тиков с прошлого раза; 0 - спросить вне очереди.
    void waitSmelter(BoryaEntity who, ServerLevel world3, int passed) {
        if (this.smelter2 == null || !OtherWorld.top(world3)) {
            return;
        }

        boolean loaded = world3.isLoaded(this.smelter2);
        boolean locked = loaded && AnyFurnace.locked(world3, this.smelter2);
        if (locked) {
            this.lockedTicks += passed;
        } else if (loaded) {
            this.lockedTicks = 0;
        }

        boolean own = this.myInFurnace() > 0 || this.debt > 0;
        boolean leftBehind = leftBehind(who, this.smelter2);
        SmelterWait wait = SmelterWait.decide(loaded, locked, own, leftBehind, this.lockedTicks);
        if (wait != SmelterWait.FORGET) {
            if (wait == SmelterWait.USE) {
                this.forgetEmpty(who, world3);
            }

            return;
        }

        int left = this.myInFurnace();
        McFriend.LOGGER
            .info(
                "Боря: железо — печку {} больше не жду ({}), моего в ней осталось {}, долг {}",
                new Object[]{this.smelter2.toShortString(), locked ? "заперта" : "далеко от дома", left, this.debt}
            );
        // The place goes to a player beside him, else to the one whose home it is, else to the only player online.
        // With several players online and none of these, nobody is told: never a stranger far away.
        HomeMemory.Home home = mainHome(who);
        Player nearest = world3.getNearestPlayer(who, 32.0);
        if (nearest == null && home != null && home.whose() != null) {
            nearest = world3.getServer().getPlayerList().getPlayer(home.whose());
        }
        if (nearest == null && world3.getServer().getPlayerList().getPlayers().size() == 1) {
            nearest = world3.getServer().getPlayerList().getPlayers().get(0);
        }
        if (left > 0 && nearest instanceof ServerPlayer player) {
            String told = PlayerLanguage.tr(player, "Боря больше не ждёт печку, его железо осталось в ней:");
            player.sendSystemMessage(Component.literal(told + " " + left + " (" + this.smelter2.toShortString() + ")"));
        }

        this.ended();
    }

    private void track(BoryaEntity who, ServerLevel world3) {
        if (this.smelter2 != null && world3.isLoaded(this.smelter2)) {
            // Запертая - не сломанная: плавка в ней идёт, запись остаётся, и убыль видна как обычно.
            Container furnace2 = Furnace.look(world3, this.smelter2);
            if (furnace2 == null) {
                this.furnaceBroke(who, world3);
            } else if (this.wasOre < 0) {
                this.tookOff(world3);
            } else {
                int ore = Furnace.ore(furnace2);
                int ingot = Furnace.ingot(furnace2);
                ItemStack inFirebox = furnace2.getItem(1);
                int delta = ore + ingot - this.wasOre - this.wasIngot;
                if (delta > 0) {
                    int returned = this.debt > 0 && this.debtWhat != IronStock.What.FUEL ? Math.min(this.debt, delta) : 0;
                    this.debt -= returned;
                    this.placed += returned;
                    this.foreign += delta - returned;
                    this.recount();
                    McFriend.LOGGER
                        .info("Боря: железо — в мою печку подложили {}: вернул долг {}, твоего теперь {}", new Object[]{delta, returned, this.foreign});
                } else if (delta < 0) {
                    int went = -delta;
                    int your = Math.min(this.foreign, went);
                    this.foreign -= your;
                    went -= your;
                    if (went > 0) {
                        ServerPlayer who2 = Furnace.whoFurnace(world3, this.smelter2);
                        went = Math.min(went, this.myInFurnace());
                        this.placed -= went;
                        if (who2 != null && went > 0) {
                            boolean INGOT = ingot < this.wasIngot;
                            this.debt = (this.debtWhat == IronStock.What.FUEL ? 0 : this.debt) + went;
                            this.debtWhat = INGOT ? IronStock.What.INGOT : IronStock.What.ORE;
                            this.debtWho = who2.getUUID();
                            this.debtThing = INGOT ? Items.IRON_INGOT : Items.RAW_IRON;
                            McFriend.LOGGER.info("Боря: железо — ты забрал из моей печки {} {}, долг {}", new Object[]{went, this.debtWhat, this.debt});
                        } else {
                            McFriend.LOGGER.info("Боря: железо — из моей печки пропало {} железа, рядом никого", went);
                        }

                        this.recount();
                    }
                }

                // Другая вещь при том же числе - ведро на месте сгоревшей лавы: огонь тоже новый.
                boolean fuelChanged = inFirebox.getCount() != this.wasFuel
                    || !inFirebox.isEmpty() && inFirebox.getItem() != this.wasFuel2;
                int burns = fuelChanged ? Furnace.burns(world3, furnace2) : 0;
                long now2 = world3.getGameTime();
                if (inFirebox.getCount() < this.wasFuel) {
                    boolean fireUnknown = burns <= 0 && AnyFurnace.lit(world3, this.smelter2, furnace2);
                    int went = fuelTaken(
                        this.wasFuel, inFirebox.getCount(), this.wasBurns, now2 - this.wasBurnsIn, burns, fireUnknown
                    );

                    // Пустое ведро из-под лавы - не топливо: кто его убрал, ничего у него не забрал.
                    boolean wasBurnable = AbstractFurnaceBlockEntity.isFuel(new ItemStack(this.wasFuel2));
                    ServerPlayer who2 = went > 0 && wasBurnable ? Furnace.whoFurnace(world3, this.smelter2) : null;
                    if (who2 != null) {
                        this.fuelTookAway += went;
                        this.fuelWho = who2.getUUID();
                        McFriend.LOGGER.info("Боря: железо — ты забрал из моей печки топливо: {} шт.", went);
                    }
                } else if (inFirebox.getCount() > this.wasFuel && this.debt > 0 && this.debtWhat == IronStock.What.FUEL) {
                    this.debt = Math.max(0, this.debt - (inFirebox.getCount() - this.wasFuel));
                    McFriend.LOGGER.info("Боря: железо — топливо вернули в печку, долг {}", this.debt);
                }

                this.wasOre = ore;
                this.wasIngot = ingot;
                this.wasFuel = inFirebox.getCount();
                if (fuelChanged) {
                    this.wasBurns = burns;
                    this.wasBurnsIn = now2;
                }

                if (!inFirebox.isEmpty()) {
                    this.wasFuel2 = inFirebox.getItem();
                }
            }
        }
    }

    public void reset() {
        this.ended();
        this.furnace = null;
        this.street = false;
        this.asked2 = false;
        this.askedNeed = 0;
        this.askedStone2 = false;
        this.debt = 0;
        this.debtWho = null;
        this.fuelTookAway = 0;
        this.fuelWho = null;
        this.brokeForgets();
        this.placesFurnace = false;
        this.recount();
    }

    public void assignedFurnace(BlockPos where) {
        this.furnace(where, false);
    }

    public void saved(CompoundTag t) {
        t.putBoolean("ЖелезоПросил", this.asked2);
        t.putInt("ЖелезоПросилНужно", this.askedNeed);
        t.putBoolean("ЖелезоПросилКамень", this.askedStone2);
        if (this.furnace != null) {
            t.putLong("ЖелезоПечка", this.furnace.asLong());
            t.putBoolean("ЖелезоПечкаНаУлице", this.street);
        }

        if (this.smelter2 != null) {
            t.putLong("ЖелезоПлавит", this.smelter2.asLong());
            t.putInt("ЖелезоПечкаЗаперта", this.lockedTicks);
            t.putInt("ЖелезоПоложил", this.placed);
            t.putInt("ЖелезоЗабрал", this.tookAway);
            t.putInt("ЖелезоЧужого", this.foreign);
            t.putBoolean("ЖелезоСказалУПечки", this.willSayFurnace);
        }

        if (this.debt > 0 && this.debtWho != null) {
            t.putInt("ЖелезоДолг", this.debt);
            t.putInt("ЖелезоДолгЧто", this.debtWhat.ordinal());
            t.putUUID("ЖелезоДолгКто", this.debtWho);
            t.putString("ЖелезоДолгВещь", BuiltInRegistries.ITEM.getKey(this.debtThing).toString());
        }

        if (this.broke != null) {
            t.putLong("ЖелезоСломана", this.broke.asLong());
            t.putBoolean("ЖелезоСломанаСвоя", this.brokeOwn);
            t.putInt("ЖелезоСЗемли", this.withGround);
            t.putInt("ЖелезоСЗемлиТоплива", this.withGroundFuel);
            t.putString("ЖелезоТопливо", BuiltInRegistries.ITEM.getKey(this.wasFuel2).toString());
            if (this.brokeWho != null) {
                t.putUUID("ЖелезоСломалКто", this.brokeWho);
            }
        }
    }

    public void readIt(CompoundTag t) {
        this.asked2 = t.getBoolean("ЖелезоПросил");
        this.askedNeed = t.getInt("ЖелезоПросилНужно");
        this.askedStone2 = t.getBoolean("ЖелезоПросилКамень");
        this.furnace = t.contains("ЖелезоПечка") ? BlockPos.of(t.getLong("ЖелезоПечка")) : null;
        this.street = t.getBoolean("ЖелезоПечкаНаУлице");
        this.smelter2 = t.contains("ЖелезоПлавит") ? BlockPos.of(t.getLong("ЖелезоПлавит")) : null;
        this.lockedTicks = t.getInt("ЖелезоПечкаЗаперта");
        this.placed = t.getInt("ЖелезоПоложил");
        this.tookAway = t.getInt("ЖелезоЗабрал");
        this.foreign = t.getInt("ЖелезоЧужого");
        this.willSayFurnace = t.getBoolean("ЖелезоСказалУПечки");
        this.wasOre = -1;
        this.deadTo = -1L;
        this.debt = t.hasUUID("ЖелезоДолгКто") ? t.getInt("ЖелезоДолг") : 0;
        this.debtWhat = IronStock.What.values()[Math.floorMod(t.getInt("ЖелезоДолгЧто"), IronStock.What.values().length)];
        this.debtWho = t.hasUUID("ЖелезоДолгКто") ? t.getUUID("ЖелезоДолгКто") : null;
        this.debtThing = thing2(t.getString("ЖелезоДолгВещь"));
        this.broke = t.contains("ЖелезоСломана") ? BlockPos.of(t.getLong("ЖелезоСломана")) : null;
        this.brokeOwn = t.getBoolean("ЖелезоСломанаСвоя");
        this.withGround = t.getInt("ЖелезоСЗемли");
        this.withGroundFuel = t.getInt("ЖелезоСЗемлиТоплива");
        this.wasFuel2 = thing2(t.getString("ЖелезоТопливо"));
        this.brokeWho = t.hasUUID("ЖелезоСломалКто") ? t.getUUID("ЖелезоСломалКто") : null;
        this.recount();
    }

    private static Item thing2(String name) {
        ResourceLocation id = name.isEmpty() ? null : ResourceLocation.tryParse(name);
        return id == null ? Items.AIR : (Item)BuiltInRegistries.ITEM.get(id);
    }

    public enum What {
        INGOT,
        ORE,
        FUEL;
    }
}
