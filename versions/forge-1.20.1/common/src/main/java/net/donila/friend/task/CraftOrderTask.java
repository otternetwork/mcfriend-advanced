package net.donila.friend.task;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntBiFunction;
import java.util.stream.Stream;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.box.SlotStore;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.PlayerLanguage;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/**
 * Работа по заказу на вещь ({@link CraftOrder}): прикинуть план партии ({@link CraftPlanner}) по мешку и сундукам
 * дома, сходить к сундукам за тем, что в плане, сделать всё по шагам - за верстаком (своим или домашним), в руках
 * (2 на 2) и в настоящей печке ({@link Smelting}), - и отнести сделанное попросившему или в сундук. Каждая операция
 * верстака - в один тик: сначала проверка рецепта по id и места в мешке, потом списать вход и положить выход; ничего
 * не теряется и не множится. Не хватает того, чего нигде нет, - подзаказ ({@link CraftSupply}) или просьба к
 * игрокам; план пересчитывается только когда шаг не вышел.
 *
 * <p>По мотивам MrGlany/myfriend-Borya-reborn {@code CraftWork} и Sollarix/mcfriend-advanced PR #289
 * {@code CraftingOrder}; исходный код DoNila.
 */
public final class CraftOrderTask implements Task {
    static final int RANK = 2;
    public static final String NAME = "делает по заказу";
    static final long PLAN_EVERY = 20L;
    static final long WAIT_RECHECK = 600L;
    static final int REPLANS = 6;
    static final int OPERATIONS = 400;
    static final int UNLOAD_TRIES = 2;
    static final int SUPPLY_TRIES = 2;
    static final double CLOSE = 2.0;
    static final double GIVE_CLOSE = 3.0;
    /** Сколько ждать места в инвентаре попросившего (giveInHands); дальше - в сундук. */
    static final long WAIT_ROOM = 1200L;
    static final double ASKER_FAR = 64.0;
    static final double TELL_FAR = 32.0;
    static final long REACH_FOR = 1200L;
    static final long WAY_OUT_EVERY = 1200L;
    /** Как часто смотреть на занятую печку, которую заказ ждёт, и сколько раз ждать её, пока не обойтись без неё. */
    static final long FURNACE_WAIT = 200L;
    static final int FURNACE_WAITS = 30;
    /** Сколько помнить через заказы, что вещь добыть не вышло ({@link #failedUntil}): 10 минут. */
    static final long FAILED_MEMORY = 20 * 60 * 10L;
    /** Сколько обходить хранилище мода, с которым не вышло ({@link #passedBy}): 5 минут или до нового заказа. */
    static final long PASS_BY = 20 * 60 * 5L;
    private Phase phase = Phase.PLAN;
    private boolean ended;
    private CraftPlanner.Plan plan;
    private int stepIndex;
    private int stepDone;
    private Map<Item, Integer> fetchLeft = new LinkedHashMap<>();
    private List<BlockPos> storages = List.of();
    private final ToTheChest chest = new ToTheChest();
    private boolean atChest;
    /** Нынешний поход - к хранилищу мода, и переложил ли он там хоть что-то. */
    private boolean atMod;
    private boolean movedAtMod;
    /** Возвращает в хранилище мода только то, что взял из него ({@link CraftStock#modOrigin}). */
    private boolean toOrigin;
    /** Хранилища модов, до которых он не дошёл или которые ничего не отдали: до какого тика обходить. */
    private final Map<BlockPos, Long> passedBy = new HashMap<>();
    /** Сколько походов к сундуку подряд ничего не дали и сколько оставалось взять, когда начался нынешний. */
    private int emptyVisits;
    private int leftBeforeVisit;
    private BlockPos table;
    private BlockPos tempTable;
    private BlockPos furnacePos;
    private BlockPos tempFurnace;
    /** Камнерез или кузнечный стол нынешнего шага. */
    private BlockPos stationPos;
    /** Что берётся в дело и неношеным (основы кузнечного стола), по нынешнему плану. */
    private Set<Item> unworn = Set.of();
    private BlockPos walkTarget;
    /** У какого блока (верстак, печка) стоит walkTarget; null - идёт не к блоку. */
    private BlockPos walkBlock;
    private int trip = -1;
    private long walkSince;
    private long sendNotBefore;
    private int sendFailed;
    private boolean unreachable;
    /** Идёт первый поход заказа, которому можно строить дорогу ({@link #beginWayOut}); чей был последний и когда снова. */
    private boolean wayOut;
    private int wayOutOrder = -1;
    private long wayOutNext;
    private int knock;
    private int tick2;
    private int replans;
    /** Тики шагов без продвижения; сбрасывается на любом продвижении: сделал вещь, забрал из печки, печка плавит. */
    private int operations;
    /** Что было в печке заказа при прошлой проверке (готовое и ход плавки); -1 - ещё не смотрел. */
    private int furnaceProgress = -1;
    private int unloadTrips;
    private long nextPlan;
    private long waitUntil;
    /** Сколько ожидаемой вещи было в мешке и сундуках, когда он стал её ждать, и когда посмотреть снова. */
    private int waitSeen;
    private long nextWaitLook;
    private Item goal = Items.AIR;
    private boolean prereq;
    /** Нынешний план - взять заказанное из сундуков дома, ничего не делая ({@link #plan}). */
    private boolean fromStock;
    private final Map<Item, Integer> supplyTries = new HashMap<>();
    /** Что этому заказу добыть не вышло: подзаказ кончился, а в мешке и сундуках не прибавилось ({@link #supply}). */
    private final Set<Item> unobtainable = new HashSet<>();
    /**
     * То же через заказы, только в памяти: вещь - до какого игрового тика помнить, что её добыть не вышло. Новый заказ
     * начинает с этим списком и не ищет снова то, чего рядом нет (60 с поиска глубинного сланца на каждую печку).
     */
    private final Map<Item, Long> failedUntil = new HashMap<>();
    /** За чем пошёл последний подзаказ и сколько этого было в мешке и сундуках, когда он начался. */
    private Item supplying = Items.AIR;
    private int supplyHad;
    /** Сколько раз этот заказ уже ждал занятую печку ({@link #waitFurnace}). */
    private int furnaceWaits;
    private int orderSeen = -1;
    private Item toldMissing = Items.AIR;
    private boolean skipAsker;
    /** До какого тика ждёт, пока у попросившего будет место в инвентаре (giveInHands); -1 - не ждёт. */
    private long roomTill = -1L;
    private CraftOrder order;

    private enum Phase {
        PLAN,
        FURNACE_BACK,
        FETCH,
        STEP,
        TIDY,
        DELIVER,
        /** Заказ отменили: взятое из хранилищ - обратно ({@link #giveBack}). */
        GIVE_BACK
    }

    @Override
    public String name() {
        return NAME;
    }

    /** Вход и выход плана ({@link CraftOrder#uses}) и сама заказанная вещь. */
    @Override
    public boolean reserves(BoryaEntity who, ItemStack stack) {
        return who.craftOrder().reserves(stack);
    }

    @Override
    public String doing() {
        CraftOrder order = this.order;
        if (this.phase == Phase.GIVE_BACK) {
            return "возвращает в сундук взятое для заказа";
        }

        return order == null || !order.active() ? "" : order.itemId() + " " + Math.min(order.made(), order.count()) + "/" + order.count() + ", " + order.phase();
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        CraftOrder order = who.craftOrder();
        if (!(who.level() instanceof ServerLevel world3) || !HouseholdChests.mayWork(who) || who.mine().locked()) {
            return false;
        }

        if (!order.active()) {
            // Заказ отменили, а взятое из хранилищ или сделанное ещё у него (или в печке): отнести обратно.
            return !order.toReturn().isEmpty() || order.backFurnace() != null;
        }

        if (!order.sub().isEmpty()) {
            if (CraftSupply.running(who, order.sub())) {
                order.phase(subPhase(order.sub()));
                return false;
            }

            McFriend.LOGGER.info("Боря: заказ — подзаказ «{}» кончился, прикидываю заново", order.sub());
            if (CraftOrder.SUB_MINE.equals(order.sub()) && who.mineOrder().forCraft()) {
                // Ждёт кирку: такой заказ добычи заказу на вещь не поможет, решаем сами.
                who.mineOrder().cancel();
            }

            order.sub("");
            this.replans = 0;
        }

        long now2 = world3.getGameTime();
        if (order.waiting() && now2 < this.waitUntil) {
            // Ждёт: браться снова только когда того, чего ждёт, стало в мешке и сундуках больше или меньше (смотрит раз в
            // секунду), а не при любой перемене в мешке - иначе он бросал свои дела каждые пару секунд.
            if (order.waitFor() == Items.AIR || now2 < this.nextWaitLook) {
                return false;
            }

            this.nextWaitLook = now2 + PLAN_EVERY;
            if (awaited(who, world3, order.waitFor()) == this.waitSeen) {
                return false;
            }
        }

        return now2 >= this.nextPlan || this.phase != Phase.PLAN;
    }

    private static String subPhase(String sub) {
        return switch (sub) {
            case CraftOrder.SUB_WOOD -> "Рубит дерево для заказа";
            case CraftOrder.SUB_MINE -> "Добывает для заказа";
            case CraftOrder.SUB_TRIP -> "Ходит в шахту для заказа";
            default -> "";
        };
    }

    @Override
    public void begin(BoryaEntity who) {
        CraftOrder order = who.craftOrder();
        this.order = order;
        if (order.number() != this.orderSeen) {
            // Новый заказ: прежние попытки подзаказов и сказанное не в счёт.
            this.orderSeen = order.number();
            this.supplyTries.clear();
            this.unobtainable.clear();
            this.passedBy.clear();
            // Что недавно (FAILED_MEMORY) не вышло добыть для прежних заказов - и этому заказу «только попросить».
            long now = who.level().getGameTime();
            this.failedUntil.values().removeIf(until -> until <= now);
            this.unobtainable.addAll(this.failedUntil.keySet());
            this.supplying = Items.AIR;
            this.supplyHad = 0;
            this.furnaceWaits = 0;
            this.toldMissing = Items.AIR;
            this.prereq = false;
            this.replans = 0;
            this.unloadTrips = 0;
            this.operations = 0;
        }

        this.ended = false;
        this.skipAsker = false;
        this.roomTill = -1L;
        this.phase = !order.active() ? Phase.GIVE_BACK : order.furnace() != null ? Phase.FURNACE_BACK : Phase.PLAN;
        this.plan = null;
        this.fromStock = false;
        this.atChest = false;
        this.table = null;
        this.furnacePos = null;
        this.stationPos = null;
        this.furnaceProgress = -1;
        this.walkTarget = null;
        this.trip = -1;
        this.knock = 0;
        this.tick2 = 0;
        this.emptyVisits = 0;
        this.beginWayOut(who, order);
    }

    // За игроком он ходит и по своим столбам и мостам (через забор загона), и заказ может застать его там, откуда пешком
    // не выйти. Поэтому первый поход заказа, начатый вне дома, без дороги пешком строит её - но не в доме и только если
    // она доводит до цели. Дальше (и чаще раза в WAY_OUT_EVERY на заказ) - только пешком.
    private void beginWayOut(BoryaEntity who, CraftOrder order) {
        HomeMemory memory = who.home();
        List<HomeMemory.Home> homes = Stream.of(memory.primaryHome(), memory.temporaryHome())
            .filter(Objects::nonNull)
            .toList();
        Predicate<BlockPos> atHome = where -> homes.stream().anyMatch(home -> BoryaBed.inHome(home, where));
        boolean again = order.number() == this.wayOutOrder && who.level().getGameTime() < this.wayOutNext;
        this.wayOut = !again && !atHome.test(who.blockPosition());
        if (this.wayOut) {
            who.noBuildingIn(atHome);
            who.buildingIfNo(true);
        }
    }

    // Первый поход пошёл - отсчитать WAY_OUT_EVERY; дошёл до сундука или не дойти - дальше без стройки (до остального
    // доходит near).
    private void watchWayOut(BoryaEntity who, CraftOrder order, long now2) {
        if (!this.wayOut) {
            return;
        }

        if ((this.atChest || this.walkTarget != null) && (order.number() != this.wayOutOrder || now2 >= this.wayOutNext)) {
            this.wayOutOrder = order.number();
            this.wayOutNext = now2 + WAY_OUT_EVERY;
        }

        if (this.unreachable || this.atChest && this.chest.arrived()) {
            this.endWayOut(who);
        }
    }

    private void endWayOut(BoryaEntity who) {
        if (this.wayOut) {
            this.wayOut = false;
            who.buildingIfNo(false);
            who.building3(false);
            who.noBuildingIn(null);
        }
    }

    @Override
    public void tick(BoryaEntity who) {
        if (this.ended || !(who.level() instanceof ServerLevel world3)) {
            return;
        }

        CraftOrder order = who.craftOrder();
        long now2 = world3.getGameTime();
        switch (this.phase) {
            case PLAN -> this.plan(who, world3, order, now2);
            case FURNACE_BACK -> this.furnaceBack(who, world3, order, now2);
            case FETCH -> this.fetch(who, world3, order, now2);
            case STEP -> this.step(who, world3, order, now2);
            case TIDY -> this.tidy(who, world3, order, now2);
            case DELIVER -> this.deliver(who, world3, order, now2);
            case GIVE_BACK -> this.giveBack(who, world3, order, now2);
        }

        this.watchWayOut(who, order, now2);
        if (this.unreachable) {
            this.unreachable = false;
            if (this.phase == Phase.GIVE_BACK) {
                // До печки отменённого заказа не дойти: её плавка остаётся там.
                McFriend.LOGGER.info("Боря: заказ отменён — до печки {} не дошёл, плавка остаётся в ней", order.backFurnace());
                order.backFurnaceDone();
                this.walkTarget = null;
            } else if (this.phase == Phase.DELIVER && !this.skipAsker) {
                // До попросившего не дойти: тогда в сундук.
                this.skipAsker = true;
                this.walkTarget = null;
            } else {
                this.stuck(who, world3, order, "Не может дойти");
            }
        }
    }

    // ---- план ----

    private void plan(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        if (now2 < this.nextPlan) {
            return;
        }

        this.nextPlan = now2 + PLAN_EVERY;
        if (order.furnace() != null) {
            // В печке ещё его плавка (не всё влезло в мешок): сначала забрать её.
            this.phase = Phase.FURNACE_BACK;
            return;
        }

        order.phase("Прикидывает, из чего сделать");
        if (!this.prereq && order.left() <= 0) {
            this.phase = Phase.DELIVER;
            return;
        }

        if (++this.replans > REPLANS) {
            this.stuck(who, world3, order, "Не выходит");
            return;
        }

        if (!this.prereq) {
            this.goal = order.item();
        }

        int howMany = this.prereq ? 1 : order.left();
        this.storages = this.withoutPassedBy(CraftStock.everywhere(who, world3), now2);
        Map<Item, List<CraftPlanner.Way>> ways = CraftPlanner.index(world3.getRecipeManager(), world3.registryAccess());
        this.unworn = CraftPlanner.smithingBases(ways);
        Map<Item, Integer> bag = CraftStock.bag(who, this.unworn);
        Map<Item, Integer> stored = CraftStock.stored(world3, this.storages, this.unworn);
        if (!CraftPlanner.knows(ways, this.goal)) {
            this.cancelled(who, world3, order, "не знаю, как это делать");
            return;
        }

        // Заказанное уже есть у него в мешке (слитки из печки): делать только недостающее. Сделанным оно считается,
        // лишь когда хватает на весь остаток заказа: до того его ещё могут потратить свои дела.
        int inBag = this.prereq ? 0 : spareInBag(this.goal, bag, order);
        if (inBag >= howMany) {
            McFriend.LOGGER.info("Боря: заказ — {} × {} уже есть в мешке: отдаю", this.goal, howMany);
            this.supplying = Items.AIR;
            order.uses(Set.of(this.goal));
            order.working();
            order.made(howMany);
            this.phase = Phase.DELIVER;
            return;
        }

        if (inBag > 0) {
            howMany -= inBag;
            McFriend.LOGGER.info("Боря: заказ — {} × {} уже есть в мешке, не хватает ещё {}", new Object[]{this.goal, inBag, howMany});
        }

        // Заказанное уже лежит в сундуках дома: сначала взять его оттуда, делать - только недостающее. Что этот же
        // заказ сам положил в сундук (отдать было некому, deliver), запасом не считается.
        this.fromStock = false;
        int inChests = this.prereq ? 0 : Math.max(0, stored.getOrDefault(this.goal, 0) - order.putAway());
        if (inChests > 0) {
            this.takeStock(who, world3, order, Math.min(inChests, howMany), howMany, now2);
            return;
        }

        BlockPos center = homeCenter(who);
        Set<CraftPlanner.Station> stations = Stations.near(world3, center);
        CraftPlanner.Station lacking = CraftPlanner.lacking(ways, this.goal, stations);
        if (lacking != null) {
            McFriend.LOGGER.info("Боря: заказ — {}: нужен {}, а у дома его нет", this.goal, lacking);
            this.stuck(who, world3, order, lacking == CraftPlanner.Station.SMITHING ? "Нет кузнечного стола" : "Нет камнереза");
            return;
        }

        boolean tableNear = tableNearby(who, world3) != null || bag.containsKey(Items.CRAFTING_TABLE);
        // Занятая печка (его же дело с железом её загрузило) - тоже печка: она освободится сама, её ждут, а свою не
        // делают и не ставят. Пока ждать не надоело (FURNACE_WAITS).
        List<BlockPos> busy = this.furnaceWaits < FURNACE_WAITS ? Stations.busyOvens(world3, center) : List.of();
        boolean plainFurnace = Smelting.freeFurnace(world3, center) != null
            || bag.containsKey(Items.FURNACE)
            || busy.stream().anyMatch(p -> Smelting.at(world3, p) != null);
        boolean blastFurnace = Stations.freeBlastFurnace(world3, center) != null || busy.stream().anyMatch(p -> Stations.blast(world3, p));
        boolean furnaceNear = plainFurnace || blastFurnace;
        CraftPlanner.Plan found = new CraftPlanner(ways, bag, stored, tableNear, furnaceNear, stations, this.unobtainable).plan(this.goal, howMany);
        if (found != null && !plainFurnace && blastFurnace && !allBlast(world3, found)) {
            // Есть только плавильная печь, а в плане есть плавка не для неё: прикинуть со своей печкой.
            furnaceNear = false;
            found = new CraftPlanner(ways, bag, stored, tableNear, furnaceNear, stations, this.unobtainable).plan(this.goal, howMany);
        }

        if (found == null) {
            McFriend.LOGGER.info("Боря: заказ — {} × {}: плана нет даже с недостачей (петля или слишком глубоко)", this.goal, howMany);
            this.stuck(who, world3, order, "Не выходит");
            return;
        }

        if (!found.complete()) {
            order.uses(found.uses());
            if (!busy.isEmpty() && (!Collections.disjoint(Stations.coming(world3, busy), found.uses()) || ownIngotsIn(who, busy, found.uses()))) {
                // Нужное плану сейчас плавится в занятой печке (слитки из его сырого железа) или уже готово в ней и
                // это его слитки: дождаться, а не добывать. Готовое заберёт в мешок его же дело с железом.
                this.waitFurnace(who, world3, order, now2);
                return;
            }

            this.supply(who, world3, order, found, bag, stored, now2);
            return;
        }

        this.supplying = Items.AIR;
        if (!found.furnace() && !busy.isEmpty() && !ovenFree(world3, center, found, bag)) {
            // Печка для плавки есть, только занята: ждать её здесь, ничего не беря из сундука. Раньше он брал вход
            // (сырое железо, уголь), у печки видел, что она занята, а дело с рудой тут же клало взятое обратно.
            this.waitFurnace(who, world3, order, now2);
            return;
        }

        // Партия, которая влезет в мешок: иначе пополам.
        int batch = howMany;
        while (!fits(who, found, 0) && batch > 1) {
            batch = Math.max(1, batch / 2);
            CraftPlanner.Plan smaller = new CraftPlanner(ways, bag, stored, tableNear, furnaceNear, stations).plan(this.goal, batch);
            if (smaller == null || !smaller.complete()) {
                break;
            }

            found = smaller;
        }

        if (!fits(who, found, batch > 1 ? 0 : 1)) {
            this.bagFull(who, world3, order, now2);
            return;
        }

        this.plan = found;
        order.uses(found.uses());
        order.working();
        this.fetchLeft = new LinkedHashMap<>(found.fetch());
        this.stepIndex = 0;
        this.stepDone = 0;
        this.knock = 0;
        this.emptyVisits = 0;
        this.phase = this.fetchLeft.isEmpty() ? Phase.STEP : Phase.FETCH;
        McFriend.LOGGER
            .info(
                "Боря: заказ — план на {} × {}{}: шагов {}, из сундуков {}, печь {} тиков{}{}",
                new Object[]{
                    this.goal,
                    batch,
                    this.prereq ? " (сначала инструмент)" : "",
                    found.steps().size(),
                    found.fetch(),
                    found.heat(),
                    found.table() ? ", свой верстак" : "",
                    found.furnace() ? ", своя печка" : ""
                }
            );
    }

    // Сколько заказанного лежит в мешке сверх сделанного этим заказом и ещё не отданного. Инструменты и броня (стопка
    // из одной вещи) не в счёт: это его снаряжение.
    static int spareInBag(Item goal, Map<Item, Integer> bag, CraftOrder order) {
        if (new ItemStack(goal).getMaxStackSize() <= 1) {
            return 0;
        }

        return Math.max(0, bag.getOrDefault(goal, 0) - order.undelivered());
    }

    // Нужны ли плану слитки, что его дело с железом положило плавиться в одну из этих печей и ещё не забрало. Только
    // своё, по счёту IronStock: готовое, которое положил игрок, сюда не входит.
    private static boolean ownIngotsIn(BoryaEntity who, List<BlockPos> busy, Set<Item> uses) {
        IronStock iron = who.stockIron();
        return uses.contains(Items.IRON_INGOT) && iron.myInFurnace() > 0 && busy.contains(iron.smelter2());
    }

    // Всю плавку плана берёт плавильная печь.
    private static boolean allBlast(ServerLevel world3, CraftPlanner.Plan found) {
        return found.steps().stream().filter(step -> step.way().smelt()).allMatch(step -> Stations.blasts(world3, step.inputs().get(0), step.way().output()));
    }

    // Найдёт ли плавка плана свободную печку, как её ищет smelt: своя печка в мешке, свободная обычная, а для руды и
    // сырого металла - и свободная плавильная. План без плавки - да.
    private static boolean ovenFree(ServerLevel world3, BlockPos center, CraftPlanner.Plan found, Map<Item, Integer> bag) {
        if (bag.containsKey(Items.FURNACE) || Smelting.freeFurnace(world3, center) != null) {
            return true;
        }

        boolean blastFree = Stations.freeBlastFurnace(world3, center) != null;
        return found.steps().stream()
            .filter(step -> step.way().smelt())
            .allMatch(step -> blastFree && Stations.blasts(world3, step.inputs().get(0), step.way().output()));
    }

    // План «взять заказанное из сундуков»: без шагов, только к сундуку; сколько взял - уже сделано (takeFrom).
    private void takeStock(BoryaEntity who, ServerLevel world3, CraftOrder order, int take, int howMany, long now2) {
        CraftPlanner.Plan stock = new CraftPlanner.Plan(this.goal, List.of(), Map.of(this.goal, take), Map.of(), Set.of(this.goal), 0, take, false, false);
        if (!fits(who, stock, 1)) {
            this.bagFull(who, world3, order, now2);
            return;
        }

        this.plan = stock;
        this.fromStock = true;
        order.uses(stock.uses());
        order.working();
        this.fetchLeft = new LinkedHashMap<>(stock.fetch());
        this.stepIndex = 0;
        this.stepDone = 0;
        this.knock = 0;
        this.emptyVisits = 0;
        this.phase = Phase.FETCH;
        McFriend.LOGGER.info("Боря: заказ — {} × {} уже есть в сундуках: беру оттуда, сделать останется {}", new Object[]{this.goal, take, howMany - take});
    }

    // Влезет ли в мешок то, что надо взять из сундуков, и сделанное (грубо: по стопкам). spare - сколько мест освободит
    // само дело: одна вещь тратит вход целиком (1), а от полных стопок на партию место не освобождается (0) - иначе
    // первой готовой вещи некуда лечь, и заказ ходит к сундуку без конца.
    private static boolean fits(BoryaEntity who, CraftPlanner.Plan found, int spare) {
        int slots = 0;
        for (Map.Entry<Item, Integer> entry : found.fetch().entrySet()) {
            int stack = Math.max(1, new ItemStack(entry.getKey()).getMaxStackSize());
            slots += (entry.getValue() + stack - 1) / stack;
        }

        int stack = Math.max(1, new ItemStack(found.target()).getMaxStackSize());
        slots += (found.made() + stack - 1) / stack;
        return slots <= CraftStock.freeSlots(who) + spare;
    }

    private void supply(
        BoryaEntity who, ServerLevel world3, CraftOrder order, CraftPlanner.Plan found, Map<Item, Integer> bag, Map<Item, Integer> stored, long now2
    ) {
        if (this.supplying != Items.AIR) {
            // Подзаказ кончился: не прибавилось - вещь для этого заказа «не добыть» (в плоском мире нет глубинного
            // сланца), и планировщик берёт другой вариант места (булыжник), а не ищет её снова.
            Item last = this.supplying;
            this.supplying = Items.AIR;
            int have = supplyCount(last, bag, stored);
            boolean mining = CraftPlanner.source(last) == CraftPlanner.Source.MINE;
            // Копал, а запаса не прибавилось: его убавил кто-то другой (игрок взял из сундука). Место не пустое, вещь
            // не «не добыть». Но так - меньше SUPPLY_TRIES раз подряд, чтобы не копать без конца в сундук с воронкой.
            boolean takenAway = mining && have <= this.supplyHad && who.mineOrder().minedSinceStart() > 0
                && this.supplyTries.getOrDefault(last, 0) < SUPPLY_TRIES;
            if (have > this.supplyHad) {
                // Поход удался: SUPPLY_TRIES ограничивает только пустые, большой заказ добывается в несколько походов.
                this.supplyTries.remove(last);
            }

            if (mining && have > this.supplyHad || takenAway) {
                // Кирка своё отработала: сломалась - можно сделать себе ещё одну (startSupply). Иначе с одними
                // досками заказ вставал бы на второй сломанной.
                this.supplyTries.remove(Items.WOODEN_PICKAXE);
            }

            if (takenAway) {
                McFriend.LOGGER.info("Боря: заказ — {} накопал, но запас убавился (было {}, стало {})", new Object[]{last, this.supplyHad, have});
            } else if (have <= this.supplyHad && !this.unobtainable.contains(last)) {
                // Рядом закрытая ему земля колонии: другому давшему заказ там, может быть, можно, не запоминаем.
                boolean remember = !Colonies.closedNear(who, order.askedBy());
                this.failed(last, now2, remember);
                if (CraftPlanner.source(last) == CraftPlanner.Source.WOOD) {
                    // Рубка не принесла ни одного бревна: деревьев рядом нет, другие брёвна - тоже не добыть.
                    for (Holder<Item> log : BuiltInRegistries.ITEM.getTagOrEmpty(ItemTags.LOGS)) {
                        this.failed(log.value(), now2, remember);
                    }
                }

                McFriend.LOGGER.info("Боря: заказ — {} добыть не вышло (было {}, стало {}): прикину без него", new Object[]{last, this.supplyHad, have});
                if (found.missing().containsKey(last)) {
                    this.nextPlan = now2;
                    return;
                }
            }
        }

        Map.Entry<Item, Integer> first = found.missing().entrySet().iterator().next();
        Item item = first.getKey();
        int howMany = first.getValue();
        int tries = this.supplyTries.getOrDefault(item, 0);
        CraftPlanner.Source source = CraftPlanner.source(item);
        McFriend.LOGGER.info("Боря: заказ — не хватает {} × {} ({}), всего недостачи {}", new Object[]{item, howMany, source, found.missing()});
        if (tries < SUPPLY_TRIES && !this.unobtainable.contains(item)) {
            this.supplyHad = supplyCount(item, bag, stored);
            String started = this.startSupply(who, world3, order, source, item, howMany);
            if (started == null) {
                return;
            }

            if (!started.isEmpty()) {
                McFriend.LOGGER.info("Боря: заказ — само не добыть: {}", started);
            }
        }

        this.ask(who, world3, order, item, howMany, now2);
    }

    // Добыть не вышло: этому заказу - только попросить, следующим (remember) - тоже, пока не пройдёт FAILED_MEMORY.
    private void failed(Item item, long now2, boolean remember) {
        this.unobtainable.add(item);
        if (remember) {
            this.failedUntil.put(item, now2 + FAILED_MEMORY);
        }
    }

    // Сколько этого в мешке и сундуках - для проверки, принёс ли подзаказ хоть что-то. Рубка приносит брёвна любого
    // дерева, поэтому за бревном считаются все брёвна.
    private static int supplyCount(Item item, Map<Item, Integer> bag, Map<Item, Integer> stored) {
        if (CraftPlanner.source(item) != CraftPlanner.Source.WOOD) {
            return bag.getOrDefault(item, 0) + stored.getOrDefault(item, 0);
        }

        int logs = 0;
        for (Map<Item, Integer> stock : List.of(bag, stored)) {
            for (Map.Entry<Item, Integer> entry : stock.entrySet()) {
                if (new ItemStack(entry.getKey()).is(ItemTags.LOGS)) {
                    logs += entry.getValue();
                }
            }
        }

        return logs;
    }

    // null - подзаказ пошёл (или сначала инструмент), иначе почему не вышло (пусто - такого подзаказа нет).
    private String startSupply(BoryaEntity who, ServerLevel world3, CraftOrder order, CraftPlanner.Source source, Item item, int howMany) {
        switch (source) {
            case WOOD -> {
                if (!CraftSupply.wood(who, howMany)) {
                    return "уже рубит";
                }

                this.supplied(order, item, CraftOrder.SUB_WOOD);
                return null;
            }
            case MINE -> {
                Block block = CraftSupply.mineBlock(item);
                String cannot = CraftSupply.mineCannot(who, block);
                if ("Боре нечем добыть такой блок".equals(cannot)
                    && !this.prereq
                    && Pickaxe.can()
                    && this.supplyTries.getOrDefault(Items.WOODEN_PICKAXE, 0) == 0) {
                    // Нечем копать: сначала сделать себе кирку (один раз за заказ), потом в добычу.
                    this.supplyTries.put(Items.WOODEN_PICKAXE, 1);
                    this.prereq = true;
                    this.goal = Items.WOODEN_PICKAXE;
                    this.replans = 0;
                    McFriend.LOGGER.info("Боря: заказ — копать нечем: сначала деревянная кирка");
                    return null;
                }

                if (!cannot.isEmpty() || !CraftSupply.mine(who, block, CraftSupply.blocksFor(item, howMany))) {
                    return cannot;
                }

                this.supplied(order, item, CraftOrder.SUB_MINE);
                return null;
            }
            case TRIP -> {
                String cannot = CraftSupply.tripCannot(who);
                // Сырое железо деревянной киркой не добыть - как серая «За углём и железом» в колесе
                if (cannot.isEmpty() && item == Items.RAW_IRON && !OwnMine.hasIronMiningPick(who)) {
                    cannot = "Нужна каменная кирка или лучше";
                }
                if (!cannot.isEmpty() || !CraftSupply.trip(who, world3, CraftSupply.tripGoal(item))) {
                    return cannot;
                }

                this.supplied(order, item, CraftOrder.SUB_TRIP);
                return null;
            }
            default -> {
                return "";
            }
        }
    }

    private void supplied(CraftOrder order, Item item, String sub) {
        this.supplyTries.merge(item, 1, Integer::sum);
        this.supplying = item;
        order.sub(sub);
        order.working();
        order.phase(subPhase(sub));
        this.replans = 0;
        this.ended = true;
    }

    // Нигде нет и самому не добыть: сказать один раз, ждать и перепроверять раз в 30 с или когда этой вещи в мешке и
    // сундуках станет больше или меньше.
    private void ask(BoryaEntity who, ServerLevel world3, CraftOrder order, Item item, int howMany, long now2) {
        order.waitFor(item, howMany);
        order.phase("Ждёт");
        this.waitUntil = now2 + WAIT_RECHECK;
        this.waitSeen = awaited(who, world3, item);
        this.nextWaitLook = now2 + PLAN_EVERY;
        this.replans = 0;
        if (item != this.toldMissing) {
            this.toldMissing = item;
            Remark.say2(who, Lines.CRAFT_ORDER_MISSING, this);
            tell(who, world3, order, "Боря, заказ: не хватает", new ItemStack(item, Math.max(1, Math.min(64, howMany))), howMany);
            McFriend.LOGGER.info("Боря: заказ — жду {} × {}", item, howMany);
        }

        this.ended = true;
    }

    private void stuck(BoryaEntity who, ServerLevel world3, CraftOrder order, String why) {
        this.dropTemp(who, world3);
        order.waitFor(Items.AIR, 0);
        order.phase(why);
        this.waitUntil = world3.getGameTime() + WAIT_RECHECK * 2;
        this.replans = 0;
        // Вернётся к заказу (принесли недостающее, печка доплавила) - с чистого счёта, а не сразу снова «Не выходит».
        this.operations = 0;
        this.prereq = false;
        Remark.say2(who, Lines.CRAFT_ORDER_STUCK, this);
        McFriend.LOGGER.info("Боря: заказ — {}: {} ({} из {})", new Object[]{why, order.itemId(), order.made(), order.count()});
        this.ended = true;
    }

    // Печка занята (её плавка кончится сама): без своей печки и без жалоб подождать её и прикинуть заново.
    private void waitFurnace(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        this.furnaceWaits++;
        order.waitFor(Items.AIR, 0);
        order.phase("Нет свободной печки");
        this.waitUntil = now2 + FURNACE_WAIT;
        this.replans = 0;
        this.operations = 0;
        McFriend.LOGGER.info("Боря: заказ — печка занята, жду её ({} из {})", this.furnaceWaits, FURNACE_WAITS);
        this.ended = true;
    }

    private void bagFull(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        if (order.undelivered() > 0) {
            this.phase = Phase.DELIVER;
            return;
        }

        if (this.unloadTrips < UNLOAD_TRIES && who.inventory().roomForOrder(who, world3, now2, "заказ")) {
            this.unloadTrips++;
            McFriend.LOGGER.info("Боря: заказ — мешок полон, схожу разгрузиться");
            this.ended = true;
            return;
        }

        this.unloadTrips = 0;
        if (this.prereq) {
            // Кирку не дал сделать полный мешок: попытка не потрачена, место появится - сделает (startSupply).
            this.supplyTries.remove(Items.WOODEN_PICKAXE);
        }
        this.stuck(who, world3, order, "Мешок полон");
    }

    private void cancelled(BoryaEntity who, ServerLevel world3, CraftOrder order, String why) {
        McFriend.LOGGER.info("Боря: заказ — бросаю {}: {}", order.itemId(), why);
        this.dropTemp(who, world3);
        Remark.say2(who, Lines.CRAFT_ORDER_STUCK, this);
        order.clear();
        this.ended = true;
    }

    // ---- сундуки ----

    private void fetch(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        order.phase("Берёт из сундука");
        // Взял всё - сначала закончить этот поход (atChest): иначе следующий, за остальным или с готовым, счёлся бы уже
        // сделанным, и хранилище мода зря обходилось бы стороной.
        if (this.fetchLeft.isEmpty() && !this.atChest) {
            this.phase = Phase.STEP;
            return;
        }

        if (!this.atChest) {
            Item next = this.fetchLeft.keySet().iterator().next();
            BlockPos where = CraftStock.with(world3, this.storages, next, this.unworn);
            if (where == null || this.emptyVisits > 1) {
                // Пока шёл, взяли или переложили: прикинуть заново.
                this.phase = Phase.PLAN;
                return;
            }

            this.goToStorage(who, world3, where);
            this.leftBeforeVisit = this.leftToFetch();
        }

        Container bag = who.bag();
        ToTheChest.Result result = this.chest.tick(
            world3,
            who,
            box -> this.takeFrom((fits, howMany) -> fromStorage(box, bag, fits, howMany), order),
            store -> this.takeFrom((fits, howMany) -> store.take(fits, howMany, new GeneralCells(bag)), order)
        );
        if (result == ToTheChest.Result.READY) {
            this.atChest = false;
            boolean took = this.leftToFetch() < this.leftBeforeVisit;
            this.emptyVisits = took ? 0 : this.emptyVisits + 1;
            BlockPos where = this.chest.chest();
            if (!took && this.atMod && CraftStock.freeSlots(who) > 0 && this.stillShows(world3, where)) {
                // Показывает вещь, а не отдаёт (место в мешке есть): без него, прикинуть заново.
                this.passBy(who, world3, where, "ничего не отдало");
                this.phase = Phase.PLAN;
            }
        } else if (result == ToTheChest.Result.NOT_STEPPED_TO) {
            this.chest.closes2(world3);
            this.atChest = false;
            if (this.atMod) {
                this.passBy(who, world3, this.chest.chest(), "не дошёл");
                this.phase = Phase.PLAN;
            } else {
                this.unreachable = true;
            }
        }
    }

    // Пойти к хранилищу: дальше его ведёт ToTheChest.
    private void goToStorage(BoryaEntity who, ServerLevel world3, BlockPos where) {
        this.chest.began2(who, where);
        this.atChest = true;
        this.atMod = CraftStock.modStorage(world3, where);
        this.movedAtMod = false;
        this.toOrigin = false;
    }

    // В хранилище ещё видно что-то из того, что осталось взять.
    private boolean stillShows(ServerLevel world3, BlockPos where) {
        List<BlockPos> only = List.of(where);
        return this.fetchLeft.keySet().stream().anyMatch(item -> CraftStock.with(world3, only, item, this.unworn) != null);
    }

    // С хранилищем мода не вышло: PASS_BY обходить его. Из-за одного такого заказ не встаёт.
    private void passBy(BoryaEntity who, ServerLevel world3, BlockPos where, String why) {
        this.chest.stop(who);
        this.endWayOut(who);
        // Сломали, пока шёл: обходить нечего, а новое на том же месте - уже другое хранилище.
        if (CraftStock.modStorage(world3, where)) {
            this.passedBy.put(where, world3.getGameTime() + PASS_BY);
        }

        this.replans = 0;
        McFriend.LOGGER.info("Боря: заказ — хранилище мода {}: {}, пока обхожусь без него", where.toShortString(), why);
    }

    private List<BlockPos> withoutPassedBy(List<BlockPos> storages, long now2) {
        this.passedBy.values().removeIf(until -> until <= now2);
        return storages.stream().filter(where -> !this.passedBy.containsKey(where)).toList();
    }

    private int leftToFetch() {
        return this.fetchLeft.values().stream().mapToInt(Integer::intValue).sum();
    }

    // У сундука: взять всё из плана, что в нём есть, ровно столько, сколько переложилось; запомнить взятое.
    // take - как брать отсюда (что подходит, сколько): из сундука fromStorage, из хранилища мода SlotStore.take.
    private void takeFrom(ToIntBiFunction<Predicate<ItemStack>, Integer> take, CraftOrder order) {
        for (Item item : List.copyOf(this.fetchLeft.keySet())) {
            int want = this.fetchLeft.get(item);
            int moved = take.applyAsInt(stack -> CraftStock.material(stack, this.unworn) && stack.is(item), want);
            if (moved >= want) {
                this.fetchLeft.remove(item);
            } else if (moved > 0) {
                this.fetchLeft.put(item, want - moved);
            }

            if (moved > 0) {
                if (this.fromStock && item == this.goal) {
                    // Заказанное из запаса: уже сделано - отдать; отменят - вернётся в сундук, как сделанное.
                    order.made(moved);
                    order.produced(item, moved);
                } else {
                    order.fetched(item, moved);
                }

                McFriend.LOGGER.info("Боря: заказ — взял из сундука {} × {}", item, moved);
            }
        }
    }

    /**
     * Из хранилища - только в общие клетки мешка ({@link #intoBag}), как и сделанное: взятая для кузнечного стола
     * алмазная кирка - вход заказа, а не его снаряжение. Сколько переложилось; что не влезло, осталось в хранилище.
     */
    static int fromStorage(Container box, Container bag, Predicate<ItemStack> fits, int howMany) {
        int moved = 0;
        for (int slot = 0; slot < box.getContainerSize() && moved < howMany; slot++) {
            ItemStack stack = box.getItem(slot);
            if (stack.isEmpty() || !fits.test(stack)) {
                continue;
            }

            ItemStack part = stack.copyWithCount(Math.min(stack.getCount(), howMany - moved));
            int want = part.getCount();
            int went = want - intoBag(bag, part).getCount();
            if (went == 0) {
                break;
            }

            stack.shrink(went);
            box.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
            moved += went;
        }

        if (moved > 0) {
            box.setChanged();
        }

        return moved;
    }

    /**
     * Заказ отменили или выполнили: что он взял из хранилищ дома ({@link CraftOrder#fetched}) и сделал из этого, не
     * отдав ({@link CraftOrder#toReturn}), и что ещё лежит в клетках запаса мешка, - в хранилище дома, не больше взятого
     * и сделанного (строки лога - «заказ отменён», как и раньше). Одна попытка: не влезло или не дойти - остаётся в
     * мешке, и взятое забывается. Пока шёл, дали новый заказ - отдаёт ему (вернётся то, что останется после него).
     */
    private void giveBack(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        if (order.active()) {
            this.ended = true;
            return;
        }

        if (order.backFurnace() != null) {
            this.furnaceGiveBack(who, world3, order, now2);
            return;
        }

        Map<Item, Integer> back = stillInBag(who, order.toReturn());
        if (back.isEmpty()) {
            order.forgetFetched();
            this.ended = true;
            return;
        }

        if (!this.atChest) {
            // Сначала взятое из хранилища мода - туда же, остальное - в сундук, нет места в сундуках - в хранилище мода.
            Predicate<ItemStack> what = stack -> back.containsKey(stack.getItem()) && CraftStock.unworn(stack);
            List<BlockPos> modStorages = this.withoutPassedBy(CraftStock.modStorages(who, world3), now2);
            BlockPos origin = CraftStock.modOrigin(who, world3, modStorages, what);
            BlockPos where = origin != null ? origin : WoodenThings.chestWhereTo(who, world3, what);
            if (where == null) {
                where = CraftStock.modWithRoom(who, world3, modStorages, what);
            }

            if (where == null) {
                McFriend.LOGGER.info("Боря: заказ отменён — взятое из сундуков и сделанное {} класть некуда, оставляю в мешке", back);
                tellLeftInBag(who, world3, order, back);
                order.forgetFetched();
                this.ended = true;
                return;
            }

            this.goToStorage(who, world3, where);
            this.toOrigin = origin != null;
        }

        ToTheChest.Result result = this.chest.tick(world3, who, box -> {
            for (Map.Entry<Item, Integer> entry : back.entrySet()) {
                int moved = toStorage(who.bag(), box, entry.getKey(), entry.getValue());
                if (moved > 0) {
                    order.returned(entry.getKey(), moved);
                    McFriend.LOGGER.info("Боря: заказ отменён — вернул в сундук {} × {}", entry.getKey(), moved);
                }
            }
        }, store -> this.giveBackTo(who, world3, store, back, order));
        if (this.atMod && result != ToTheChest.Result.GO) {
            // Хранилище мода берёт не всё: что осталось - следующим походом. Ничего не легло или не дошёл - без него.
            this.chest.closes2(world3);
            this.atChest = false;
            if (!this.movedAtMod) {
                this.passBy(who, world3, this.chest.chest(), "вернуть туда не вышло");
            }

            return;
        }

        if (result == ToTheChest.Result.READY || result == ToTheChest.Result.NOT_STEPPED_TO) {
            if (result == ToTheChest.Result.NOT_STEPPED_TO) {
                this.chest.closes2(world3);
                McFriend.LOGGER.info("Боря: заказ отменён — до сундука не дошёл, взятое остаётся в мешке");
                tellLeftInBag(who, world3, order, stillInBag(who, order.toReturn()));
            }

            this.atChest = false;
            order.forgetFetched();
            this.ended = true;
        }
    }

    // Взятое и сделанное - в хранилище мода, сколько оно примет; toOrigin - только то, что взято из него.
    private void giveBackTo(
        BoryaEntity who, ServerLevel world3, SlotStore store, Map<Item, Integer> back, CraftOrder order
    ) {
        Set<ItemStack> stockStacks = stockStacks(who.bag());
        for (Map.Entry<Item, Integer> entry : back.entrySet()) {
            Predicate<ItemStack> fits = stack -> stockStacks.contains(stack)
                && stack.is(entry.getKey())
                && CraftStock.unworn(stack)
                && (!this.toOrigin || store.where().equals(StockOrder.origin(who, world3, stack)));
            int moved = store.putFrom(who.bag(), fits, entry.getValue());
            if (moved > 0) {
                this.movedAtMod = true;
                order.returned(entry.getKey(), moved);
                McFriend.LOGGER.info("Боря: заказ отменён — вернул в хранилище мода {} × {}", entry.getKey(), moved);
            }
        }
    }

    /**
     * Заказ отменили, пока в печке плавилось его: подойти, забрать готовое (то, что заказ ждал) и невыплавленный вход
     * (то, что в это готовое плавится), и записать их к сделанному - дальше они идут в сундук обычным путём. Топливо
     * остаётся в печке. Чужое в печке не трогается, и такое же, доложенное игроком, - тоже: берёт не больше своего.
     */
    private void furnaceGiveBack(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        BlockPos where = order.backFurnace();
        Item output = order.backFurnaceItem();
        Container furnace = Stations.oven(world3, where);
        if (furnace == null) {
            String why = AnyFurnace.locked(world3, where) ? "заперта, плавка остаётся в ней" : "больше нет";
            McFriend.LOGGER.info("Боря: заказ отменён — печка {}: {}", where.toShortString(), why);
            order.backFurnaceDone();
            return;
        }

        if (!this.nearBlock(who, world3, where, CLOSE + 1.0, now2)) {
            return;
        }

        Gaze.eye3(who, Vec3.atCenterOf(where));
        Item input = furnace.getItem(Furnace.ENTRANCE).getItem();
        int expected = order.backFurnaceCount();
        int ready = Smelting.ready(furnace, output);
        int ownInput = Smelting.ownInput(expected, ready, Smelting.waiting(furnace), order.backFurnaceMade());
        boolean sameKind = Stations.cooked(world3, furnace.getItem(Furnace.ENTRANCE)) == output;
        int took = Smelting.take(who, furnace, output, expected);
        int tookBack = sameKind ? Smelting.takeBack(who, furnace, input, ownInput) : 0;
        order.produced(output, took);
        order.produced(input, tookBack);
        who.swing(InteractionHand.MAIN_HAND);
        McFriend.LOGGER.info("Боря: заказ отменён — забрал из печки {} × {} и {} × {}", new Object[]{output, took, input, tookBack});
        order.backFurnaceDone();
    }

    // Сколько взятого и сделанного ещё в клетках запаса мешка (неношеное, без NBT, кроме Damage:0), не больше их.
    private static Map<Item, Integer> stillInBag(BoryaEntity who, Map<Item, Integer> fetched) {
        Map<Item, Integer> back = new LinkedHashMap<>();
        Container bag = who.bag();
        for (Map.Entry<Item, Integer> entry : fetched.entrySet()) {
            int there = 0;
            for (int i : CraftStock.stockSlots(bag)) {
                ItemStack stack = bag.getItem(i);
                if (stack.is(entry.getKey()) && CraftStock.unworn(stack)) {
                    there += stack.getCount();
                }
            }

            if (Math.min(there, entry.getValue()) > 0) {
                back.put(entry.getKey(), Math.min(there, entry.getValue()));
            }
        }

        return back;
    }

    /**
     * Из клеток запаса мешка (общие и для блоков) - в хранилище: снаряжение в клетках инструментов не трогается, даже
     * если это такая же вещь. Box.move берёт только стопки этих клеток (сравнение по самой стопке, не по виду).
     */
    private static int toStorage(Container bag, Container box, Item item, int howMany) {
        Set<ItemStack> stockStacks = stockStacks(bag);
        return Box.move(bag, box, stack -> stockStacks.contains(stack) && stack.is(item) && CraftStock.unworn(stack), howMany);
    }

    // Сами стопки клеток запаса (сравнение по ссылке).
    private static Set<ItemStack> stockStacks(Container bag) {
        Set<ItemStack> stockStacks = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i : CraftStock.stockSlots(bag)) {
            stockStacks.add(bag.getItem(i));
        }

        return stockStacks;
    }

    // ---- шаги ----

    private void step(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        if (this.plan == null || this.stepIndex >= this.plan.steps().size()) {
            this.phase = Phase.TIDY;
            return;
        }

        CraftPlanner.Step step = this.plan.steps().get(this.stepIndex);
        if (++this.operations > OPERATIONS) {
            this.stuck(who, world3, order, "Не выходит");
            return;
        }

        if (step.way().smelt()) {
            this.smelt(who, world3, order, step, now2);
        } else if (CraftPlanner.aside(step.way().station())) {
            this.atStation(who, world3, order, step, now2);
        } else {
            this.craft(who, world3, order, step, now2);
        }
    }

    // Камнерез или кузнечный стол у дома: подойти, постучать, как за верстаком, и сделать по одной операции.
    private void atStation(BoryaEntity who, ServerLevel world3, CraftOrder order, CraftPlanner.Step step, long now2) {
        CraftPlanner.Station station = step.way().station();
        boolean smithing = station == CraftPlanner.Station.SMITHING;
        order.phase(smithing ? "Работает за кузнечным столом" : "Работает на камнерезе");
        if (!Stations.is(world3, this.stationPos, station)) {
            this.stationPos = Stations.nearest(world3, homeCenter(who), station);
            this.knock = 0;
            if (this.stationPos == null) {
                this.stuck(who, world3, order, smithing ? "Нет кузнечного стола" : "Нет камнереза");
                return;
            }
        }

        if (!this.nearBlock(who, world3, this.stationPos, CLOSE, now2)) {
            return;
        }

        Gaze.eye3(who, Vec3.atCenterOf(this.stationPos));
        if (this.knock < Workshop.KNOCK) {
            if (this.tick2++ % Workshop.BETWEEN == 0) {
                who.swing(InteractionHand.MAIN_HAND);
                this.knock++;
            }

            return;
        }

        if (this.tick2++ % 5 != 0) {
            return;
        }

        CraftOrderTask.Made made = Stations.once(who, world3, step);
        if (made == Made.DONE) {
            world3.playSound(null, this.stationPos, Stations.sound(station), SoundSource.BLOCKS, 0.7F, 0.9F + who.getRandom().nextFloat() * 0.2F);
            // Следующий шаг - на том же станке: стучать заново не надо.
            int knocked = this.knock;
            this.made(who, world3, order, step, made, now2);
            boolean same = this.plan != null && this.stepIndex < this.plan.steps().size() && this.plan.steps().get(this.stepIndex).way().station() == station;
            this.knock = same ? knocked : 0;
        } else {
            this.made(who, world3, order, step, made, now2);
        }
    }

    private void craft(BoryaEntity who, ServerLevel world3, CraftOrder order, CraftPlanner.Step step, long now2) {
        if (step.way().table()) {
            order.phase("Работает за верстаком");
            if (this.table == null || !world3.getBlockState(this.table).is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE)) {
                this.table = tableNearby(who, world3);
                this.knock = 0;
                if (this.table == null && !this.placeTable(who, world3)) {
                    this.stuck(who, world3, order, "Негде поставить верстак");
                    return;
                }
            }

            if (!this.nearBlock(who, world3, this.table, CLOSE, now2)) {
                return;
            }

            Gaze.eye3(who, Vec3.atCenterOf(this.table));
            if (this.knock < Workshop.KNOCK) {
                if (this.tick2++ % Workshop.BETWEEN == 0) {
                    who.swing(InteractionHand.MAIN_HAND);
                    world3.playSound(null, this.table, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.7F, 0.85F + who.getRandom().nextFloat() * 0.2F);
                    this.knock++;
                }

                return;
            }
        } else {
            order.phase("Мастерит");
            this.stopWalking(who);
        }

        if (this.tick2++ % 5 != 0) {
            return;
        }

        Made made = craftOnce(who, world3, step);
        if (made == Made.DONE && !step.way().table()) {
            who.swing(InteractionHand.MAIN_HAND);
            world3.playSound(null, who.blockPosition(), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 0.4F, 1.1F);
        }

        this.made(who, world3, order, step, made, now2);
    }

    // Что вышло из одной операции верстака или станка.
    private void made(BoryaEntity who, ServerLevel world3, CraftOrder order, CraftPlanner.Step step, Made made, long now2) {
        switch (made) {
            case DONE -> {
                if (step.way().output() == order.item() && !this.prereq) {
                    order.made(step.way().made());
                }

                if (!this.prereq) {
                    // Сделанное из материалов заказа: отменят - вернуть в сундук. Кирка «сначала себе» - его.
                    // Сделанное раньше и потраченное сейчас уже не вернуть (по одному на место рецепта).
                    for (Item input : step.inputs()) {
                        order.usedUp(input, 1);
                    }

                    order.produced(step.way().output(), step.way().made());
                }

                // Любая сделанная вещь, и промежуточная, - продвижение.
                this.operations = 0;

                this.nextStepIfDone(step);
            }
            case NO_ROOM -> this.bagFull(who, world3, order, now2);
            default -> {
                McFriend.LOGGER.info("Боря: заказ — шаг {} не вышел ({}), прикину заново", step.way().id(), made);
                this.phase = Phase.PLAN;
            }
        }
    }

    private void nextStepIfDone(CraftPlanner.Step step) {
        if (++this.stepDone >= step.times()) {
            this.stepIndex++;
            this.stepDone = 0;
            boolean nextTable = this.plan != null && this.stepIndex < this.plan.steps().size() && this.plan.steps().get(this.stepIndex).way().table();
            if (!nextTable || !step.way().table()) {
                this.knock = 0;
            }
        }
    }

    enum Made {
        DONE,
        NO_INPUT,
        NO_ROOM,
        CHANGED
    }

    /**
     * Одна операция верстака, целиком в одном тике: рецепт по id из нынешнего менеджера (после /reload он мог
     * пропасть), вход из мешка, проверка совпадения, место под выход и остатки на копии мешка - и только потом
     * списать вход и положить выход.
     */
    static Made craftOnce(BoryaEntity who, ServerLevel world3, CraftPlanner.Step step) {
        CraftPlanner.Way way = step.way();
        Optional<? extends Recipe<?>> found = world3.getRecipeManager().byKey(way.id());
        if (found.isEmpty() || !(found.get() instanceof CraftingRecipe recipe)) {
            return Made.CHANGED;
        }

        Container bag = who.bag();
        int width = way.gridWidth();
        int height = way.gridHeight();
        NonNullList<ItemStack> grid = NonNullList.withSize(width * height, ItemStack.EMPTY);
        Map<Integer, Integer> used = new HashMap<>();
        for (int k = 0; k < way.slots().size(); k++) {
            int slot = slotWith(bag, step.inputs().get(k), used);
            if (slot < 0) {
                return Made.NO_INPUT;
            }

            used.merge(slot, 1, Integer::sum);
            int cell = way.shaped() ? way.cells().get(k) : k;
            grid.set(cell, bag.getItem(slot).copyWithCount(1));
        }

        // Клетки - готовым списком: setItem у этого контейнера дёргает меню, а меню нет (как WoodenThings.plankFrom).
        TransientCraftingContainer input = new TransientCraftingContainer(null, width, height, grid);
        if (!recipe.matches(input, world3)) {
            return Made.CHANGED;
        }

        ItemStack output = recipe.assemble(input, world3.registryAccess());
        if (output.isEmpty() || !output.is(way.output())) {
            return Made.CHANGED;
        }

        List<ItemStack> results = new java.util.ArrayList<>();
        results.add(output);
        for (ItemStack rest : recipe.getRemainingItems(input)) {
            if (!rest.isEmpty()) {
                results.add(rest);
            }
        }

        if (!roomAfter(bag, used, results)) {
            return Made.NO_ROOM;
        }

        for (Map.Entry<Integer, Integer> spent : used.entrySet()) {
            ItemStack stack = bag.getItem(spent.getKey());
            stack.shrink(spent.getValue());
            if (stack.isEmpty()) {
                bag.setItem(spent.getKey(), ItemStack.EMPTY);
            }
        }

        bag.setChanged();
        for (ItemStack result : results) {
            ItemStack remainder = intoBag(bag, result);
            if (!remainder.isEmpty()) {
                // Не должно случиться: место проверено на копии мешка.
                Toss.underFeet(who, remainder, who.position());
            }
        }

        McFriend.LOGGER.debug("Боря: заказ — сделал {} × {}", output.getCount(), output.getItem());
        return Made.DONE;
    }

    // Общие клетки, потом ячейки для блоков (CraftStock.stockSlots): там тоже запас заказа.
    static int slotWith(Container bag, Item item, Map<Integer, Integer> used) {
        for (int i : CraftStock.stockSlots(bag)) {
            ItemStack stack = bag.getItem(i);
            if (CraftStock.plain(stack) && stack.is(item) && stack.getCount() > used.getOrDefault(i, 0)) {
                return i;
            }
        }

        return -1;
    }

    // Влезут ли результаты, когда вход уже списан: проверка на копии мешка, сам мешок не трогается.
    static boolean roomAfter(Container bag, Map<Integer, Integer> used, List<ItemStack> results) {
        if (!(bag instanceof BoryaSack)) {
            return results.stream().allMatch(result -> Box.room(bag, result) >= result.getCount());
        }

        BoryaSack copy = new BoryaSack();
        for (int i = 0; i < bag.getContainerSize() && i < copy.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i).copy();
            stack.shrink(used.getOrDefault(i, 0));
            copy.setItem(i, stack.isEmpty() ? ItemStack.EMPTY : stack);
        }

        for (ItemStack result : results) {
            if (!intoBag(copy, result.copy()).isEmpty()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Сделанное заказом - только в общие клетки мешка, а не в клетки инструментов, как {@code stow}: там его
     * снаряжение, которое заказ не тратит. Так сделанная по дороге алмазная кирка остаётся запасом заказа: следующий
     * шаг (кузнечный стол) её находит, а новый план считает её в мешке и не делает вторую. Вернёт, что не влезло.
     */
    static ItemStack intoBag(Container bag, ItemStack stack) {
        int general = Math.min(BoryaSack.USUALLY2, bag.getContainerSize());
        for (int i = 0; i < general && !stack.isEmpty(); i++) {
            ItemStack there = bag.getItem(i);
            if (!there.isEmpty() && ItemStack.isSameItemSameTags(there, stack) && bag.canPlaceItem(i, stack)) {
                int put = Math.min(stack.getCount(), Math.min(there.getMaxStackSize(), bag.getMaxStackSize()) - there.getCount());
                if (put > 0) {
                    there.grow(put);
                    stack.shrink(put);
                }
            }
        }

        for (int i = 0; i < general && !stack.isEmpty(); i++) {
            if (bag.getItem(i).isEmpty() && bag.canPlaceItem(i, stack)) {
                int put = Math.min(stack.getCount(), Math.min(stack.getMaxStackSize(), bag.getMaxStackSize()));
                bag.setItem(i, stack.split(put));
            }
        }

        bag.setChanged();
        return stack;
    }

    private boolean placeTable(BoryaEntity who, ServerLevel world3) {
        if (!WoodenThings.craftingTableInSack(who)) {
            return false;
        }

        BlockPos where = WoodenThings.whereSetDown(world3, who, who.blockPosition());
        if (where == null || !WoodenThings.setDownCraftingTable(who, world3, where)) {
            return false;
        }

        this.table = where;
        this.tempTable = where;
        McFriend.LOGGER.info("Боря: заказ — поставил свой верстак {}", where.toShortString());
        return true;
    }

    private void smelt(BoryaEntity who, ServerLevel world3, CraftOrder order, CraftPlanner.Step step, long now2) {
        Item input = step.inputs().get(0);
        if (order.furnace() == null) {
            boolean blasts = Stations.blasts(world3, input, step.way().output());
            boolean wrongKind = Stations.blast(world3, this.furnacePos) && !blasts;
            if (this.furnacePos == null || wrongKind || !Stations.freeOven(world3, this.furnacePos)) {
                // Руду и сырой металл - в плавильную печь у дома, если она свободна: вдвое быстрее.
                BlockPos center = homeCenter(who);
                this.furnacePos = blasts ? Stations.freeBlastFurnace(world3, center) : null;
                if (this.furnacePos == null) {
                    this.furnacePos = Smelting.freeFurnace(world3, center);
                }

                if (this.furnacePos == null && !this.placeFurnace(who, world3)) {
                    boolean waitable = this.furnaceWaits < FURNACE_WAITS
                        && Stations.busyOvens(world3, center).stream().anyMatch(p -> Smelting.at(world3, p) != null || blasts && Stations.blast(world3, p));
                    if (waitable) {
                        // Печка есть, только занята: подождать её.
                        this.waitFurnace(who, world3, order, now2);
                    } else {
                        this.stuck(who, world3, order, "Нет свободной печки");
                    }

                    return;
                }
            }

            order.phase(Stations.blast(world3, this.furnacePos) ? "Плавит в плавильной печи" : "Плавит в печке");
            if (!this.nearBlock(who, world3, this.furnacePos, CLOSE, now2)) {
                return;
            }

            Container furnace = Stations.oven(world3, this.furnacePos);
            if (furnace == null || !Stations.freeOven(world3, this.furnacePos)) {
                this.furnacePos = null;
                return;
            }

            Gaze.eye3(who, Vec3.atCenterOf(this.furnacePos));
            int loaded = Smelting.load(who, furnace, input, Math.min(step.times() - this.stepDone, Smelting.BATCH));
            if (loaded == 0) {
                this.phase = Phase.PLAN;
                return;
            }

            if (!Smelting.fuel(who, world3, furnace, loaded * step.way().cook())) {
                McFriend.LOGGER.info("Боря: заказ — топлива в мешке меньше, чем на {} × {}", loaded, input);
            }

            who.swing(InteractionHand.MAIN_HAND);
            if (!this.prereq) {
                order.usedUp(input, loaded);
            }

            order.furnace(this.furnacePos, step.way().output(), loaded * step.way().made(), step.way().made());
            McFriend.LOGGER.info("Боря: заказ — положил в печку {} {} × {}", this.furnacePos.toShortString(), input, loaded);
            return;
        }

        order.phase(Stations.blast(world3, order.furnace()) ? "Плавит в плавильной печи" : "Плавит в печке");
        int took = this.atFurnace(who, world3, order, now2);
        if (took < 0) {
            return;
        }

        this.stepDone +=Math.max(1, took / Math.max(1, step.way().made()));
        if (this.stepDone >= step.times()) {
            this.stepIndex++;
            this.stepDone = 0;
        }
    }

    private boolean placeFurnace(BoryaEntity who, ServerLevel world3) {
        if (!Furnace.inSack(who)) {
            return false;
        }

        BlockPos where = WoodenThings.whereSetDown(world3, who, who.blockPosition());
        if (where == null || !Furnace.setDown2(who, world3, where)) {
            return false;
        }

        this.furnacePos = where;
        this.tempFurnace = where;
        McFriend.LOGGER.info("Боря: заказ — поставил свою печку {}", where.toShortString());
        return true;
    }

    // Ждать у печки, пока выплавится; -1 - ещё плавится (или идёт), иначе сколько забрал.
    private int atFurnace(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        BlockPos where = order.furnace();
        if (AnyFurnace.locked(world3, where)) {
            // Плавка заказа осталась внутри: печку он помнит и проверит снова, когда кончится ожидание.
            this.stuck(who, world3, order, "Печка заперта");
            return -1;
        }

        Container furnace = Stations.oven(world3, where);
        if (furnace == null) {
            McFriend.LOGGER.info("Боря: заказ — печки {} больше нет", where.toShortString());
            order.furnaceDone();
            this.phase = Phase.PLAN;
            return -1;
        }

        if (!this.nearBlock(who, world3, where, CLOSE + 1.0, now2)) {
            return -1;
        }

        Gaze.eye3(who, Vec3.atCenterOf(where));
        if (this.tick2++ % 20 != 0) {
            return -1;
        }

        Item output = order.furnaceItem();
        int ready = Smelting.ready(furnace, output);
        boolean lit = AnyFurnace.lit(world3, where, furnace);
        int waiting = Smelting.waiting(furnace);
        int ownInput = Smelting.ownInput(order.furnaceCount(), ready, waiting, order.furnaceMade());
        int toTakeBack = 0;
        int tookBack = 0;
        if (ready < order.furnaceCount() && waiting > 0) {
            // Топливо - только на свой вход: доложенное игроком он за свой счёт не плавит.
            if (!lit && Furnace.fire(world3, furnace) <= 0 && !Smelting.fuel(who, world3, furnace, ownInput * 200)) {
                // Топливо кончилось, а в мешке нет: забрать готовое и свой вход, прикинуть заново. Вход, который
                // плавится не в то, что ждёт заказ, и лишний сверх своего положил игрок: он остаётся в печке.
                ItemStack entrance = furnace.getItem(Furnace.ENTRANCE);
                if (Stations.cooked(world3, entrance) == output) {
                    toTakeBack = ownInput;
                    tookBack = Smelting.takeBack(who, furnace, entrance.getItem(), toTakeBack);
                } else {
                    McFriend.LOGGER.info("Боря: заказ — в печке {} чужое {}, не трогаю", where.toShortString(), entrance.getItem());
                }
            } else {
                // Печка плавит (готового стало больше или плавка продвинулась) - ожидание не в счёт тиков без
                // продвижения. Стоит (выход занят чужим, огонь не берётся) - считается, как и было.
                int progress = ready * 1000 + AnyFurnace.cooking(furnace);
                if (progress != this.furnaceProgress) {
                    this.furnaceProgress = progress;
                    this.operations = 0;
                }

                return -1;
            }
        }

        int took = Smelting.take(who, furnace, output, order.furnaceCount());
        who.swing(InteractionHand.MAIN_HAND);
        if (output == order.item() && !this.prereq) {
            order.made(took);
        }

        if (!this.prereq) {
            order.produced(output, took);
        }

        this.furnaceProgress = -1;
        if (took > 0) {
            this.operations = 0;
        }

        if (took < ready && took < order.furnaceCount() || tookBack < toTakeBack) {
            // Мешок полон: остальное ждёт в печке, заказ её помнит (иначе печка «занята» неизвестно чем), и сначала
            // разгрузиться или отдать сделанное.
            McFriend.LOGGER.info("Боря: заказ — из печки взял {} из {}: мешок полон, остальное заберу потом", took, ready);
            int stillExpected = Smelting.stillExpected(order.furnaceCount(), took, tookBack, order.furnaceMade());
            order.furnace(where, output, stillExpected, order.furnaceMade());
            this.bagFull(who, world3, order, now2);
            return -1;
        }

        McFriend.LOGGER.info("Боря: заказ — забрал из печки {} × {}", output, took);
        order.furnaceDone();
        if (took == 0) {
            this.phase = Phase.PLAN;
        }

        return took;
    }

    private void furnaceBack(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        order.phase("Плавит в печке");
        if (order.furnace() == null || this.atFurnace(who, world3, order, now2) >= 0) {
            if (this.phase == Phase.FURNACE_BACK) {
                this.phase = Phase.PLAN;
            }
        }
    }

    // Всё сделано: забрать свой верстак и печку, потом отдать или делать следующую партию.
    private void tidy(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        if (this.prereq) {
            this.prereq = false;
            this.goal = order.item();
            this.replans = 0;
        }

        if (this.tempTable != null) {
            if (!this.near(who, this.tempTable, GIVE_CLOSE, now2)) {
                return;
            }

            WoodenThings.tookAwayCraftingTable(who, world3, this.tempTable);
            this.tempTable = null;
            this.table = null;
        }

        if (this.tempFurnace != null) {
            if (!this.near(who, this.tempFurnace, GIVE_CLOSE, now2)) {
                return;
            }

            Furnace.tookAway(who, world3, this.tempFurnace);
            this.tempFurnace = null;
            this.furnacePos = null;
        }

        this.replans = 0;
        this.unloadTrips = 0;
        this.phase = order.left() <= 0 ? Phase.DELIVER : Phase.PLAN;
    }

    // Заказ отменили или он встал: свой верстак со своей печкой унести сразу, где бы ни стоял.
    private void dropTemp(BoryaEntity who, ServerLevel world3) {
        if (this.tempTable != null) {
            WoodenThings.tookAwayCraftingTable(who, world3, this.tempTable);
            this.tempTable = null;
        }

        if (this.tempFurnace != null && Furnace.tookAway(who, world3, this.tempFurnace)) {
            this.tempFurnace = null;
        }
    }

    // ---- отдать ----

    private void deliver(BoryaEntity who, ServerLevel world3, CraftOrder order, long now2) {
        Item target = order.item();
        int inBag = HouseholdChests.howManyInSack(who, stack -> stack.is(target));
        int give = Math.min(order.undelivered(), inBag);
        if (give <= 0) {
            if (order.left() <= 0) {
                this.done(who, world3, order, "в мешке ничего не осталось");
            } else {
                this.phase = Phase.PLAN;
            }

            return;
        }

        ServerPlayer asker = this.skipAsker ? null : asker(who, world3, order);
        if (asker != null) {
            order.phase("Несёт заказ");
            if (!this.near(who, asker.blockPosition(), GIVE_CLOSE, now2)) {
                return;
            }

            Gaze.eye3(who, asker);
            if (HandOver.closed(who, asker)) {
                this.giveInHands(who, asker, order, give, now2);
                if (order.delivered() >= order.count()) {
                    this.done(who, world3, order, "всё отдано");
                }

                return;
            }

            int given = 0;
            Container bag = who.bag();
            for (int i = 0; i < bag.getContainerSize() && given < give; i++) {
                ItemStack stack = bag.getItem(i);
                if (stack.is(target)) {
                    ItemStack part = stack.split(Math.min(stack.getCount(), give - given));
                    if (stack.isEmpty()) {
                        bag.setItem(i, ItemStack.EMPTY);
                    }

                    Toss.underFeet(who, part, asker.position());
                    given += part.getCount();
                }
            }

            bag.setChanged();
            order.delivered(given);
            McFriend.LOGGER.info("Боря: заказ — отдал {} {} × {}", asker.getName().getString(), target, given);
        } else {
            if (!this.atChest) {
                BlockPos where = WoodenThings.chestWhereTo(who, world3, stack -> stack.is(target));
                if (where == null) {
                    // В сундуках места нет: в хранилище мода, если оно такое принимает.
                    List<BlockPos> modStorages = this.withoutPassedBy(CraftStock.modStorages(who, world3), now2);
                    where = CraftStock.modWithRoom(who, world3, modStorages, stack -> stack.is(target));
                }

                if (where == null) {
                    this.done(who, world3, order, "отдать некому и класть некуда: в мешке");
                    return;
                }

                this.goToStorage(who, world3, where);
            }

            order.phase("Кладёт заказ в сундук");
            final int want = give;
            ToTheChest.Result result = this.chest.tick(world3, who, box -> {
                int moved = Box.move(who.bag(), box, stack -> stack.is(target), want);
                order.delivered(moved);
                order.putAway(moved);
                McFriend.LOGGER.info("Боря: заказ — положил в сундук {} × {}", target, moved);
            }, store -> {
                int moved = store.putFrom(who.bag(), stack -> stack.is(target), want);
                this.movedAtMod = moved > 0;
                order.delivered(moved);
                order.putAway(moved);
                McFriend.LOGGER.info("Боря: заказ — положил в хранилище мода {} × {}", target, moved);
            });
            if (this.atMod && result != ToTheChest.Result.GO) {
                this.chest.closes2(world3);
                this.atChest = false;
                if (!this.movedAtMod) {
                    this.passBy(who, world3, this.chest.chest(), "положить туда не вышло");
                }
            } else if (result == ToTheChest.Result.READY) {
                this.atChest = false;
            } else if (result == ToTheChest.Result.NOT_STEPPED_TO) {
                this.chest.closes2(world3);
                this.atChest = false;
                this.done(who, world3, order, "до сундука не дошёл: в мешке");
                return;
            }
        }

        if (order.delivered() >= order.count()) {
            this.done(who, world3, order, "всё отдано");
        } else if (order.undelivered() <= 0 && order.left() > 0) {
            this.phase = Phase.PLAN;
        }
    }

    // Бросить нельзя (HandOver): прямо в инвентарь, а нет места - ждёт рядом до WAIT_ROOM и несёт остаток в сундук.
    private void giveInHands(BoryaEntity who, ServerPlayer asker, CraftOrder order, int give, long now2) {
        Item target = order.item();
        int given = HandOver.give(who, asker, stack -> stack.is(target), give);
        if (given > 0) {
            order.delivered(given);
            this.roomTill = -1L;
            McFriend.LOGGER.info("Боря: заказ — отдал в руки {} {} × {}", asker.getName().getString(), target, given);
        } else if (this.roomTill < 0L) {
            this.roomTill = now2 + WAIT_ROOM;
            McFriend.LOGGER.info("Боря: заказ — у {} нет места, жду", asker.getName().getString());
        } else if (now2 > this.roomTill) {
            this.skipAsker = true;
            McFriend.LOGGER.info("Боря: заказ — места у {} так и нет, несу в сундук", asker.getName().getString());
        }
    }

    private void done(BoryaEntity who, ServerLevel world3, CraftOrder order, String how) {
        int made = Math.min(order.made(), order.count());
        ItemStack thing = new ItemStack(order.item(), Math.max(1, Math.min(64, made)));
        this.dropTemp(who, world3);
        if (made < order.count()) {
            // Мешок полон, а отдать некому и класть некуда: заказ кончается недоделанным и так и говорит.
            McFriend.LOGGER.info("Боря: заказ — сделан не весь: {} × {} из {} ({})", new Object[]{order.itemId(), made, order.count(), how});
            Remark.say2(who, Lines.CRAFT_ORDER_PARTIAL, this);
            tell(who, world3, order, "Боря, заказ сделан не весь:", thing, made + "/" + order.count());
        } else {
            McFriend.LOGGER.info("Боря: заказ — готово: {} × {} ({})", new Object[]{order.itemId(), made, how});
            Remark.say2(who, Lines.CRAFT_ORDER_DONE, this);
            tell(who, world3, order, "Боря, заказ готов:", thing, made);
        }

        // Отдать было некому, и заказ (или часть) он положил в сундук: сказать, где искать и сколько.
        if (order.putAway() > 0) {
            tell(who, world3, order, "Боря, лежит в сундуке:", thing, order.putAway());
        }

        // Заказ кончился: оставшееся от взятого и сделанного (8 сырой меди из распакованного блока) он относит обратно
        // в сундук тем же путём, что и при отмене (claims -> GIVE_BACK, не больше того, что ещё в мешке). Что не влезло
        // в мешок и осталось в печке, забирает оттуда тоже как при отмене: одна попытка, печки нет - забывает.
        order.cancelled();
        this.ended = true;
    }

    // ---- общее ----

    static ServerPlayer asker(BoryaEntity who, ServerLevel world3, CraftOrder order) {
        if (order.askedBy() == null) {
            return null;
        }

        Player player = world3.getPlayerByUUID(order.askedBy());
        return player instanceof ServerPlayer you && you.isAlive() && !you.isSpectator() && you.distanceTo(who) <= ASKER_FAR ? you : null;
    }

    // Вернуть некуда или не вышло: сказать, где вещи, иначе похоже, что они пропали.
    private static void tellLeftInBag(BoryaEntity who, ServerLevel world3, CraftOrder order, Map<Item, Integer> left) {
        for (Map.Entry<Item, Integer> entry : left.entrySet()) {
            tell(who, world3, order, "Боря, от заказа осталось у него в мешке:", new ItemStack(entry.getKey()), entry.getValue());
        }
    }

    /** Сообщение в чат попросившему и игрокам рядом: текст на их языке и вещь (её имя переводит клиент). */
    static void tell(BoryaEntity who, ServerLevel world3, CraftOrder order, String russian, ItemStack thing, int howMany) {
        tell(who, world3, order, russian, thing, String.valueOf(howMany));
    }

    /** То же, а сколько - готовой строкой: «27/40». */
    static void tell(BoryaEntity who, ServerLevel world3, CraftOrder order, String russian, ItemStack thing, String howMany) {
        for (ServerPlayer player : world3.players()) {
            boolean asked = player.getUUID().equals(order.askedBy());
            if (asked || player.distanceTo(who) <= TELL_FAR) {
                player.sendSystemMessage(
                    Component.literal(PlayerLanguage.tr(player, russian) + " ").append(thing.getHoverName()).append(" ×" + howMany)
                );
            }
        }
    }

    /**
     * Подойти к верстаку, печке или станку. Место рядом выбирается по тому, где он сейчас, и из ямы под домом две
     * стороны верстака чередовались с каждым шагом: поход начинался заново, а найденная дорога наверх пропадала. Поэтому
     * в пути место не меняется, а другая сторона того же блока после неудачи - та же попытка, счёт идёт дальше.
     */
    private boolean nearBlock(BoryaEntity who, ServerLevel world3, BlockPos block, double close, long now2) {
        boolean same = this.walkTarget != null && block.equals(this.walkBlock);
        boolean going = same && this.trip >= 0 && who.trip() == this.trip;
        BlockPos stand = going ? this.walkTarget : WoodenThings.whereGettingUp(world3, who, block);
        if (same) {
            this.walkTarget = stand.immutable();
        }

        boolean there = this.near(who, stand, close, now2);
        this.walkBlock = block.immutable();
        if (!there && this.operations > 0) {
            // Дорога - не работа без толку (OPERATIONS): у похода свой предел, REACH_FOR и три неудачи.
            this.operations--;
        }

        return there;
    }

    private boolean near(BoryaEntity who, BlockPos stand, double close, long now2) {
        double toward = Math.hypot(who.getX() - (stand.getX() + 0.5), who.getZ() - (stand.getZ() + 0.5));
        if (toward <= close && Math.abs(who.getY() - stand.getY()) < 2.5) {
            if (this.walkTarget != null) {
                this.endWayOut(who);
            }

            this.stopWalking(who);
            return true;
        }

        if (!stand.equals(this.walkTarget)) {
            this.walkTarget = stand.immutable();
            this.walkBlock = null;
            this.walkSince = now2;
            this.sendFailed = 0;
            this.trip = -1;
        }

        if (now2 - this.walkSince > REACH_FOR || this.sendFailed >= 3) {
            this.unreachable = true;
            return false;
        }

        boolean going = this.trip >= 0 && who.trip() == this.trip;
        if (!going && now2 >= this.sendNotBefore) {
            if (this.trip >= 0) {
                this.sendFailed++;
            }

            if (who.sendTo(stand)) {
                this.trip = who.trip();
            } else {
                this.trip = -1;
                this.sendFailed++;
            }

            this.sendNotBefore = now2 + 20L;
        }

        return false;
    }

    private void stopWalking(BoryaEntity who) {
        if (this.trip >= 0 && who.trip() == this.trip) {
            who.stop();
        }

        this.trip = -1;
        this.walkTarget = null;
    }

    static BlockPos homeCenter(BoryaEntity who) {
        HomeMemory.Home home = who.home().home();
        return home == null ? who.blockPosition() : BlockPos.containing(home.x(), home.lower(), home.z());
    }

    // Верстак дома (без дома - рядом с ним), в 32 блоках.
    static BlockPos tableNearby(BoryaEntity who, ServerLevel world3) {
        return WoodenThings.craftingTableNearby(world3, homeCenter(who));
    }

    // Сколько ожидаемой вещи (и неношеной, если это инструмент) в мешке и хранилищах дома: стало другим - пора
    // перепроверить, не принесли ли её. Вместе с тем, из чего она делается одним шагом (ждёт кожу - и кроличью кожу):
    // принесли любое - тоже сразу.
    private static int awaited(BoryaEntity who, ServerLevel world3, Item item) {
        Set<Item> watched = new HashSet<>();
        watched.add(item);
        for (CraftPlanner.Way way : CraftPlanner.index(world3.getRecipeManager(), world3.registryAccess()).getOrDefault(item, List.of())) {
            for (List<Item> slot : way.slots()) {
                watched.addAll(slot);
            }
        }

        Map<Item, Integer> bag = CraftStock.bag(who, watched);
        Map<Item, Integer> stored = CraftStock.stored(world3, CraftStock.everywhere(who, world3), watched);
        int count = 0;
        for (Item one : watched) {
            count += bag.getOrDefault(one, 0) + stored.getOrDefault(one, 0);
        }

        return count;
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended || !who.craftOrder().active() && this.phase != Phase.GIVE_BACK || !HouseholdChests.mayWork(who);
    }

    @Override
    public void end(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3) {
            if (this.atChest) {
                this.chest.closes2(world3);
                this.chest.stop(who);
            }

            if (!who.craftOrder().active()) {
                this.dropTemp(who, world3);
            }
        }

        this.atChest = false;
        this.stopWalking(who);
        who.hurry(false);
        this.endWayOut(who);
    }
}
