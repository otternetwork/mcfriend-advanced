package net.donila.friend.task;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.home.Landscape;
import net.donila.friend.home.Placed;
import net.donila.friend.home.Structures;
import net.donila.friend.item.FormerOwnerPickaxe;
import net.donila.friend.meter.Tiredness;
import net.donila.friend.move.Breaking;
import net.donila.friend.move.Terrain;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Работа по заказу добычи ({@link MineOrder}): Боря ищет такие же блоки вокруг места заказа, от ближних к дальним,
 * подходит, ломает подходящим инструментом и подбирает дроп в мешок; лишнее потом уносит в сундук обычным порядком.
 * Блоки, поставленные игроками ({@link Placed}), дом и чужие постройки не трогает. Кирка сломалась - заказ ждёт
 * новую с тем же счётом; мешок забит - сходит разгрузиться и продолжит.
 *
 * <p>По мотивам Serj-Kir/mcfriend-remake {@code task/ДобычаПоЗаказу} и MrGlany/myfriend-Borya-reborn
 * {@code ДобычаПоЗаказу}, {@code OrderSearch}, {@code OrderHarvest}.
 */
public final class MineOrderTask implements Task {
    static final int RANK = 2;
    public static final String ORDER = "заказ_добычи";
    public static final String STOP = "заказ_добычи_хватит";
    static final String TITLE = "Добудь такой же";
    static final int[] HOW_MANY = new int[]{16, 32, 64};
    // Скан идёт кусками раз в 4 тика, чтобы не грузить тик сервера; ближние клетки проверяются первыми.
    static final int SCAN_PER_STEP = 1500;
    static final int SCAN_EVERY = 4;
    // Дольше 20 с к одному блоку не идём, трижды не дошёл - тоже бросаем его.
    static final long REACH_FOR = 400L;
    static final int SEND_TRIES = 3;
    static final long RESEND = 20L;
    // Три минуты работы без единого блока - честно сдаётся, а не стоит «добывает по заказу» вечно.
    static final long WITHOUT_BLOCK = 3600L;
    static final int UNLOAD_TRIES = 2;
    static final double HAND = 4.5;
    private Iterator<BlockPos> scan;
    private boolean minedThisScan;
    /** За этот проход видел нужный блок на земле колонии, закрытой давшему заказ. */
    private boolean sawClosed;
    private long scanNext;
    private final ArrayDeque<BlockPos> vein = new ArrayDeque<>();
    private final LongOpenHashSet cannot = new LongOpenHashSet();
    /** Номер заказа ({@link MineOrder#number}), к которому относится cannot. */
    private int cannotFor;

    private BlockPos target;
    // Последний выбранный блок, а до первого - середина заказа: между двумя блоками цели нет, а дело всё ещё там.
    private BlockPos lastTarget;
    private BlockPos stand;
    private BlockPos beating;
    private long targetSince;
    private int trip = -1;
    private int sendFailed;
    private long sendNotBefore;
    private long minedIn;
    private int unloadTrips;
    private String progress = "";
    private boolean ended;

    @Override
    public String name() {
        return "добывает по заказу";
    }

    @Override
    public BlockPos workAt() {
        return this.lastTarget;
    }

    @Override
    public String doing() {
        return this.progress + (this.target == null ? "" : ", блок " + this.target.toShortString());
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public UUID doneFor(BoryaEntity who) {
        MineOrder order = who.mineOrder();
        if (!order.active()) {
            return null;
        }

        return order.forCraft()
            ? ColonyPerson.ofSupply(order.asker(), who.getUUID(), who.craftOrder().askedBy())
            : order.asker();
    }

    @Override
    public boolean claims(BoryaEntity who) {
        MineOrder order = who.mineOrder();
        if (!order.active() || !(who.level() instanceof ServerLevel) || who.ordered() || who.isSleeping() || who.inFaint() || Tiredness.rested(who)) {
            return false;
        }


        if (order.waitingTool()) {
            if (who.tickCount % 20 != 0 || !hasTool(who, order.block().defaultBlockState())) {
                return false;
            }

            order.waitingTool(false);
            McFriend.LOGGER.info("Боря: заказ добычи — есть чем копать {}, продолжаю ({} из {})", order.blockId(), order.mined(), order.want());
        }

        return true;
    }

    @Override
    public void begin(BoryaEntity who) {
        MineOrder order = who.mineOrder();
        // Тот же заказ после перерыва помнит, до чего не дошёл; новый, пусть и точно такой же, пробует всё заново.
        if (order.number() != this.cannotFor) {
            this.cannotFor = order.number();
            this.cannot.clear();
            this.unloadTrips = 0;
        }

        this.ended = false;
        this.lastTarget = order.center();
        this.scan = scanFrom(order.center());
        this.minedThisScan = false;
        this.sawClosed = false;
        this.scanNext = 0L;
        this.vein.clear();
        this.target = null;
        this.stand = null;
        this.beating = null;
        this.trip = -1;
        this.minedIn = who.level().getGameTime();
        McFriend.LOGGER
            .info(
                "Боря: заказ добычи — {}: добыто {} из {}, ищу в {} бл. от {}",
                new Object[]{order.blockId(), order.mined(), order.want(), MineOrder.RADIUS, order.center().toShortString()}
            );
    }


    private static Iterator<BlockPos> scanFrom(BlockPos center) {
        return BlockPos.withinManhattan(center, MineOrder.RADIUS, MineOrder.DEPTH, MineOrder.RADIUS).iterator();
    }

    @Override
    public void tick(BoryaEntity who) {
        if (this.ended || !(who.level() instanceof ServerLevel world3)) {
            return;
        }

        MineOrder order = who.mineOrder();
        Block wanted = order.block();
        long now2 = world3.getGameTime();
        this.progress = order.blockId() + " " + order.mined() + "/" + order.want();
        if (wanted == null) {
            this.ended = true;
            return;
        }

        if (now2 - this.minedIn > WITHOUT_BLOCK) {
            McFriend.LOGGER.info("Боря: заказ добычи — {} с ни одного блока {}, бросаю ({} из {})", WITHOUT_BLOCK / 20L, order.blockId(), order.mined(), order.want());
            this.say(who, order, Lines.MINE_ORDER_NONE);
            order.cancel();
            this.ended = true;
            return;
        }

        if (this.target == null) {
            if (!who.onGround()) {
                return;
            }

            this.target = this.next(who, world3, order, wanted, now2);
            if (this.target == null) {
                return;
            }

            this.lastTarget = this.target;
        }

        BlockPos b = this.target;
        BlockState s = world3.getBlockState(b);
        if (!MineOrder.source(wanted, s.getBlock()) || Placed.of(world3).exists(b) || Landscape.built(s)
            || Colonies.closed(who, b)) {
            // Блок уже кто-то сломал или поставил своими руками, или колония закрыла землю: просто следующий.
            this.dropTarget(who, world3);
            return;
        }

        if (underPlayer(world3, b)) {
            // Игрок встал на этот блок: не ждать, пока он сойдёт, а взять другой.
            this.dropTarget(who, world3);
            return;
        }

        // Блок под собой не ломает: подойдёт и встанет рядом.
        boolean underFeet = b.equals(BlockPos.containing(who.getX(), who.getY() - 0.01, who.getZ()));
        if (who.onGround() && !underFeet && Blocks.tookOut(world3, who.position(), who.getEyePosition(), b)) {
            if (this.trip >= 0 && who.trip() == this.trip) {
                who.stop();
            }

            this.trip = -1;
            if (!b.equals(this.beating)) {
                Pickaxe.toolFor(who, s);
                ItemStack tool = who.getMainHandItem();
                if (!Breaking.withMines(s, ItemStack.EMPTY) && !(usable(tool) && Breaking.withMines(s, tool))) {
                    this.waitTool(who, order);
                    return;
                }

                if (!this.room(who, world3, b, s, now2)) {
                    return;
                }

                this.beating = b;
            }

            who.digDoes();
            ItemStack hand = who.getMainHandItem();
            if (Burrow.diggingOut(who, world3, b, this)) {
                if (hand == who.getMainHandItem() && hand.isDamageableItem() && hand.getDestroySpeed(s) > 1.0F) {
                    HeldWear.wear(hand, who);
                }

                this.beating = null;
                this.target = null;
                this.minedIn = now2;
                this.minedThisScan = true;
                this.unloadTrips = 0;
                for (Direction d : Direction.values()) {
                    this.vein.add(b.relative(d));
                }

                if (order.mined(1)) {
                    McFriend.LOGGER.info("Боря: заказ добычи — готово: {} × {}", order.blockId(), order.want());
                    this.say(who, order, Lines.MINE_ORDER_DONE);
                    order.cancel();
                    this.ended = true;
                }
            }
        } else {
            this.walk(who, now2);
        }
    }

    private BlockPos next(BoryaEntity who, ServerLevel world3, MineOrder order, Block wanted, long now2) {
        Placed placed = Placed.of(world3);
        while (!this.vein.isEmpty()) {
            BlockPos p = this.vein.poll();
            if (this.candidate(who, world3, order, wanted, placed, p) && this.choose(who, world3, p, now2)) {
                return p;
            }
        }

        if (now2 < this.scanNext) {
            return null;
        }

        this.scanNext = now2 + SCAN_EVERY;
        for (int visited = 0; visited < SCAN_PER_STEP && this.scan.hasNext(); visited++) {
            BlockPos p = this.scan.next();
            if (this.candidate(who, world3, order, wanted, placed, p)) {
                BlockPos found = p.immutable();
                if (this.choose(who, world3, found, now2)) {
                    return found;
                }
            }
        }

        if (!this.scan.hasNext()) {
            if (this.minedThisScan) {
                // За проход что-то добыл: под выкопанным могли открыться новые блоки, пройдём ещё раз.
                this.scan = scanFrom(order.center());
                this.minedThisScan = false;
                this.sawClosed = false;
            } else if (!order.forCraft() && (this.sawClosed || Colonies.closed(who, order.center()))) {
                McFriend.LOGGER.info("Боря: заказ добычи — земля колонии закрыта, бросаю ({} из {})", order.mined(), order.want());
                who.said().forgets(Lines.COLONY_CLOSED);
                this.say(who, order, Lines.COLONY_CLOSED);
                order.cancel();
                this.ended = true;
            } else {
                McFriend.LOGGER
                    .info(
                        "Боря: заказ добычи — {} в {} бл. от {} больше не нашёл ({} из {})",
                        new Object[]{order.blockId(), MineOrder.RADIUS, order.center().toShortString(), order.mined(), order.want()}
                    );
                this.say(who, order, Lines.MINE_ORDER_NONE);
                order.cancel();
                this.ended = true;
            }
        }

        return null;
    }

    private boolean candidate(BoryaEntity who, ServerLevel world3, MineOrder order, Block wanted, Placed placed, BlockPos p) {
        BlockPos center = order.center();
        int dx = p.getX() - center.getX();
        int dz = p.getZ() - center.getZ();
        if (this.cannot.contains(p.asLong())
            || Math.abs(p.getY() - center.getY()) > MineOrder.DEPTH
            || dx * dx + dz * dz > MineOrder.RADIUS * MineOrder.RADIUS
            || !world3.isLoaded(p)
            || !MineOrder.source(wanted, world3.getBlockState(p).getBlock())
            || placed.exists(p)
            || Landscape.built(world3.getBlockState(p))
            || inHome(who, p)
            || underPlayer(world3, p)) {
            return false;
        }

        boolean open = false;
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            BlockState ns = world3.getBlockState(n);
            if (!ns.getFluidState().isEmpty()) {
                // Рядом вода или лава: сломает - разольётся.
                return false;
            }

            if (ns.getCollisionShape(world3, n).isEmpty()) {
                open = true;
            }
        }

        if (open && Colonies.closed(who, p)) {
            this.sawClosed = true;
            return false;
        }

        return open;
    }

    private static boolean underPlayer(ServerLevel world3, BlockPos p) {
        for (Player player : world3.players()) {
            if (player.getBoundingBox().intersects(new AABB(p).inflate(0.0, 1.0, 0.0))) {
                return true;
            }
        }

        return false;
    }

    private static boolean inHome(BoryaEntity who, BlockPos p) {
        HomeMemory memory = who.home();
        for (HomeMemory.Home home : new HomeMemory.Home[]{memory.primaryHome(), memory.temporaryHome()}) {
            if (home != null && BoryaBed.inHome(home, p)) {
                return true;
            }
        }

        return false;
    }

    /** Берёт блок в работу, если есть, где встать рядом, и он не часть чужой постройки. */
    private boolean choose(BoryaEntity who, ServerLevel world3, BlockPos p, long now2) {
        BlockPos place3 = standFor(who, world3, p);
        if (place3 == null) {
            // Не запоминаем: выкопает соседний блок - и встать, может быть, будет где; проверит на следующем проходе.
            return false;
        }

        if (Structures.existsParts(world3, p)) {
            this.cannot.add(p.asLong());
            return false;
        }

        this.stand = place3;
        this.targetSince = now2;
        this.trip = -1;
        this.sendFailed = 0;
        this.sendNotBefore = 0L;
        return true;
    }

    private static BlockPos standFor(BoryaEntity who, ServerLevel world3, BlockPos p) {
        BlockPos best2 = null;
        double nearest = Double.MAX_VALUE;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int dy = -1; dy <= 1; dy++) {
                BlockPos feet = p.relative(d).above(dy);
                Vec3 eye2 = new Vec3(feet.getX() + 0.5, feet.getY() + who.getEyeHeight(), feet.getZ() + 0.5);
                if (world3.isLoaded(feet) && eye2.distanceTo(Vec3.atCenterOf(p)) <= HAND && Terrain.standable(world3, feet, who.getBbHeight())) {
                    double off = feet.distToCenterSqr(who.position());
                    if (off < nearest) {
                        nearest = off;
                        best2 = feet.immutable();
                    }
                }
            }
        }

        return best2;
    }

    private void walk(BoryaEntity who, long now2) {
        if (now2 - this.targetSince > REACH_FOR || this.sendFailed >= SEND_TRIES) {
            this.cannot.add(this.target.asLong());
            this.dropTarget(who, (ServerLevel)who.level());
            return;
        }

        boolean going = this.trip >= 0 && who.trip() == this.trip;
        if (!going && now2 >= this.sendNotBefore) {
            if (this.trip >= 0) {
                // Прошлый поход кончился, а дотянуться так и не вышло.
                this.sendFailed++;
            }

            who.hurry(who.distanceToSqr(Vec3.atCenterOf(this.stand)) > 256.0);
            if (who.sendTo(this.stand)) {
                this.trip = who.trip();
            } else {
                this.trip = -1;
                this.sendFailed++;
            }

            this.sendNotBefore = now2 + RESEND;
        }
    }

    private void dropTarget(BoryaEntity who, ServerLevel world3) {
        if (this.trip >= 0 && who.trip() == this.trip) {
            who.stop();
        }

        if (this.beating != null) {
            world3.destroyBlockProgress(who.getId(), this.beating, -1);
        }

        this.trip = -1;
        this.target = null;
        this.stand = null;
        this.beating = null;
    }

    // Заказ ради заказа на вещь идёт молча: отчитывается сам заказ на вещь.
    private void say(BoryaEntity who, MineOrder order, net.minecraft.resources.ResourceLocation kind) {
        if (!order.forCraft()) {
            Remark.say2(who, kind, this);
        }
    }

    /** Кирка сломалась или такой блок нечем взять: заказ ждёт инструмент, счёт остаётся. */
    private void waitTool(BoryaEntity who, MineOrder order) {
        order.waitingTool(true);
        McFriend.LOGGER.info("Боря: заказ добычи — нечем копать {}, жду инструмент ({} из {})", order.blockId(), order.mined(), order.want());
        this.say(who, order, Lines.MINE_ORDER_NO_TOOL);
        this.ended = true;
    }

    /** Есть ли куда положить дроп. Нет - сходит разгрузиться в сундук; некуда и это - заказ кончается. */
    private boolean room(BoryaEntity who, ServerLevel world3, BlockPos b, BlockState s, long now2) {
        if (!(who.bag() instanceof BoryaSack sack)) {
            return true;
        }

        // Мир ломает блок без инструмента (Level.destroyBlock), так и считаем дроп.
        List<ItemStack> drops = Block.getDrops(s, world3, b, null, who, ItemStack.EMPTY);
        boolean fits = true;
        for (ItemStack drop : drops) {
            if (!sack.canAddItem(drop)) {
                fits = false;
                break;
            }
        }

        if (fits) {
            return true;
        }

        MineOrder order = who.mineOrder();
        if (this.unloadTrips < UNLOAD_TRIES && who.inventory().roomForOrder(who, world3, now2, "заказ добычи")) {
            this.unloadTrips++;
        } else {
            McFriend.LOGGER.info("Боря: заказ добычи — мешок забит, сундука с местом нет, кончаю ({} из {})", order.mined(), order.want());
            this.say(who, order, Lines.MINE_ORDER_FULL);
            order.cancel();
        }

        this.ended = true;
        return false;
    }

    /** Блок берётся только киркой, а копать киркой Боря ещё не научился (навык «Кирка»). */
    static boolean pickaxeNotLearned(BlockState s) {
        return s.requiresCorrectToolForDrops() && s.is(BlockTags.MINEABLE_WITH_PICKAXE) && !Pickaxe.can();
    }

    /** Есть ли у Бори, чем добыть блок так, чтобы с него упал дроп (с учётом навыков на кирки). */
    static boolean hasTool(BoryaEntity who, BlockState s) {
        if (Breaking.withMines(s, ItemStack.EMPTY) || usable(who.getMainHandItem()) && Breaking.withMines(s, who.getMainHandItem())) {
            return true;
        }

        for (int i = 0; i < who.bag().getContainerSize(); i++) {
            ItemStack tool = who.bag().getItem(i);
            if (usable(tool) && Breaking.withMines(s, tool)) {
                return true;
            }
        }

        return false;
    }

    // Тот же отбор, что в WalkerEntity.takeBestFor: иначе «есть чем копать» и «нечем копать» сменяют друг друга без конца.
    private static boolean usable(ItemStack s) {
        return !s.isEmpty()
            && !ToolKind.broken(s)
            && !ToolKind.gavel(s)
            && !FormerOwnerPickaxe.hid(s)
            && !BoryaSack.shovelNotAlongStrength(s)
            && (!ToolKind.pickaxe(s) || Pickaxe.can() && BoryaSack.alongStrength(s));
    }

    @Override
    public boolean done(BoryaEntity who) {
        MineOrder order = who.mineOrder();
        return this.ended || !order.active() || order.waitingTool() || who.isSleeping() || who.inFaint() || Tiredness.rested(who);
    }

    @Override
    public void end(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3) {
            this.dropTarget(who, world3);
        }

        who.hurry(false);
        this.vein.clear();
        this.scan = null;
    }

    /** Пункты колеса: «Добудь такой же» (16/32/64) по блоку в руке или «Хватит добывать», пока заказ идёт. */
    public static void wheel(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer, String wait) {
        if (borya.mineOrder().active()) {
            answer.add(new WheelShow.Answer(STOP, "Хватит добывать", true, ""));
            return;
        }

        String cannot = cannot(player, borya, wait);
        if (cannot.isEmpty()) {
            for (int howMany : HOW_MANY) {
                answer.add(new WheelShow.Answer(ORDER + ":" + howMany, String.valueOf(howMany), true, "", Wheel.ASKED + "/" + TITLE));
            }
        } else {
            answer.add(new WheelShow.Answer(ORDER, TITLE, false, cannot, Wheel.ASKED));
        }
    }

    private static String cannot(ServerPlayer player, BoryaEntity borya, String wait) {
        Block sample = MineOrder.sample(player.getMainHandItem());
        if (sample == null) {
            return "Возьми в руку блок-образец";
        }

        return cannotFor(borya, sample, wait);
    }

    /** Почему этот блок сейчас не заказать (серая кнопка колеса или окна заказа), или пустая строка. */
    public static String cannotFor(BoryaEntity borya, Block sample, String wait) {
        String unfit = MineOrder.unfit(sample.defaultBlockState());
        if (unfit != null) {
            return unfit;
        }

        if (borya.conduct() == BoryaEntity.SeeOff.CONDUCT) {
            return "Сначала проводи Борю";
        } else if (borya.mine().locked()) {
            return "Сначала выйдите из шахты";
        } else if (borya.walled() != null) {
            return "Боря замурован";
        } else if (borya.inFaint()) {
            return "Боря в обмороке";
        } else if (borya.isSleeping()) {
            return "Боря спит";
        } else if (borya.angry() && borya.angryRefusal()) {
            return "Боря злится";
        } else if (Tiredness.tired(borya)) {
            return "Боря устал";
        } else if (borya.firewood() != null && borya.firewood().go2() && !borya.firewood().oneself
            || borya.ownMine().inTrip()
            || borya.foundFood() != null
            || borya.craftOrder().active()) {
            // Дрова себе - не поручение, как и в Orders.notFree: дорубит и возьмётся.
            return "Боря занят другим поручением";
        } else if (pickaxeNotLearned(sample.defaultBlockState())) {
            return "Боря ещё не умеет копать киркой";
        } else if (!hasTool(borya, sample.defaultBlockState())) {
            return "Боре нечем добыть такой блок";
        } else {
            return wait;
        }
    }

    public static boolean isChoice(String id) {
        return STOP.equals(id) || id.startsWith(ORDER + ":");
    }

    public static boolean choice(ServerPlayer player, BoryaEntity borya, String id) {
        MineOrder order = borya.mineOrder();
        if (STOP.equals(id)) {
            McFriend.LOGGER.info("Боря: колесо — «Хватит добывать»: {} {} из {}", order.blockId(), order.mined(), order.want());
            order.cancel();
            borya.answer2(Lines.MINE_ORDER_STOP, player);
            return true;
        }

        int howMany;
        try {
            howMany = Integer.parseInt(id.substring(ORDER.length() + 1));
        } catch (NumberFormatException wrong) {
            // id пришёл от клиента: незнакомое число - не наш пункт, без падения.
            McFriend.LOGGER.info("Боря: колесо — незнакомый пункт «{}»", id);
            return false;
        }

        Block sample = MineOrder.sample(player.getMainHandItem());
        if (sample == null) {
            return false;
        }

        if (Foe.nearbyDangerous(borya)) {
            borya.answer2(Lines.FIGHT_DANGEROUS, player, Foe.toneRefusal(borya));
            McFriend.LOGGER.info("Боря: колесо — «Добудь такой же», а рядом злой: сейчас опасно");
            return true;
        }

        if (!order.start(player.getUUID(), player.blockPosition(), sample, howMany)) {
            return false;
        }

        if (borya.switched("ходить за мной")) {
            borya.flip("ходить за мной", false);
        }

        borya.answer2(Lines.MINE_ORDER_START, player);
        McFriend.LOGGER
            .info(
                "Боря: колесо — «Добудь такой же»: {} × {} в {} бл. от {}, попросил {}",
                new Object[]{order.blockId(), howMany, MineOrder.RADIUS, order.center().toShortString(), player.getName().getString()}
            );
        return true;
    }
}
