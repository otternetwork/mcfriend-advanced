package net.donila.friend.task;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.box.SlotStore;
import net.donila.friend.box.Storage;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.home.Placed;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * «Залутай сундук и отнеси домой»: у сундука постройки или данжа, который ещё никто не открывал, Боря по просьбе с колеса обыскивает
 * ближайший такой сундук, берёт в мешок, что влезет, идёт домой («Иди домой») и раскладывает взятое по сундукам дома.
 * Свои вещи не трогает: домой уходит ровно то, что он вынул из сундука.
 *
 * <p>Ничей сундук - ванильный сундук или бочка (не ловушка, без замка, не Lootr и не сундук модов), не поставлен
 * игроком ({@link Placed}), не в доме, времянке или старом доме Бори и рядом с ними, и ещё ни разу не открытый (есть
 * {@code LootTable}): в открытый кто-то мог уже положить свои вещи, такой не трогаем никогда. Ищет в
 * {@link #AROUND} блоках от игрока только в загруженных чанках.
 *
 * <p>Мешок полон - остальное лежит в сундуке. Такой сундук он открыл сам, и что в нём осталось из той добычи, он
 * помнит ({@link #leftovers}): пункт колеса предлагает этот сундук снова, и из него он берёт только оставшееся тогда
 * (что игрок положил туда потом, не трогает).
 *
 * <p>Что ещё нести и что осталось в сундуках, помнит только в памяти: после перезапуска взятое просто лежит в мешке
 * как обычное лишнее, а начатый сундук больше не предлагается.
 * Домой кладёт по общему правилу хранилищ ({@link Storage}): в {@code Container} или в {@link SlotStore} мода. По мотивам Serj-Kir/mcfriend-remake {@code task/ЛутаетДанж} (там лут несли игроку).
 */
public final class DungeonLoot implements Task {
    public static final String LOOT = "лут_домой";
    static final int RANK = 12;
    static final int AROUND = 16;
    static final int HIGHER_LOWER = 6;
    static final double BORYA_NEAR = 32.0;
    static final double HOME_AROUND = 24.0;
    static final long ORDER_WAITS = 2400L;
    static final long LOOK_HOME_EVERY = 200L;
    static final int HOME_TRIES = 3;
    static final int CHESTS_AT_HOME = 4;
    private static final String[] GOING = new String[]{
        "Сейчас гляну, что там в сундуке.",
        "Ладно, посмотрю, что там лежит.",
        "Пойду проверю этот сундук."
    };
    private static final String[] TOOK = new String[]{
        "Взял. Отнесу домой.",
        "Есть добыча! Несу домой.",
        "Неплохо. Это пойдёт домой."
    };
    private static final String[] NOTHING = new String[]{
        "Пусто тут.",
        "Ничего нет, зря шёл.",
        "Тут уже всё вынесли."
    };
    private static final String[] BAG_FULL = new String[]{
        "Мешок полный, ничего не влезает.",
        "Некуда класть, мешок забит.",
        "Не влезет, мешок и так полный."
    };
    private static final String[] NOT_FREE = new String[]{
        "Нет, это чей-то сундук. Не трогаю.",
        "Это уже не ничьё. Не полезу.",
        "Чужое не беру."
    };
    private static final String[] AT_HOME = new String[]{
        "Принёс добычу домой.",
        "Всё, лут дома.",
        "Разложил добычу по сундукам."
    };
    // Столько начатых сундуков он помнит; старше - забывает.
    static final int LEFTOVERS_MOST = 16;
    private final TowardTheChest trip = new TowardTheChest(64.0);
    private final List<ItemStack> loot = new ArrayList<>();
    // Половины сундуков, которые он развернул сам и не вынес целиком: что в каждой осталось из той добычи.
    private final Map<GlobalPos, List<ItemStack>> leftovers = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<GlobalPos, List<ItemStack>> eldest) {
            return this.size() > LEFTOVERS_MOST;
        }
    };
    private BlockPos chest;
    private UUID asked;
    private long orderedAt;
    private BlockPos store;
    private int stores;
    private int homeTries;
    // Хранилища дома, до которых с этой добычей не дошёл: второй раз к ним не идёт.
    private final Set<BlockPos> storesNoRoad = new HashSet<>();
    private long lookIn = Long.MIN_VALUE / 2;
    private boolean byChest;
    private BlockPos opened;
    private long pauseTo;
    private boolean moved;
    private boolean ended;

    @Override
    public String name() {
        return "лутает сундук";
    }

    @Override
    public String doing() {
        return this.chest != null ? "сундук " + this.chest.toShortString() : (this.store == null ? "" : "домой в " + this.store.toShortString());
    }

    @Override
    public int rank() {
        return RANK;
    }

    /** Пункт колеса - только когда рядом с игроком есть ничей сундук. */
    public static void wheel(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer, String wait) {
        if (nearest(player, borya) == null) {
            return;
        }

        String cannot = borya.inFaint()
            ? "Боря в обмороке"
            : (borya.isSleeping() ? "Боря спит" : (borya.angry() ? "Боря злится" : (borya.home().home() == null ? "Дома нет"
                : (player.distanceTo(borya) > BORYA_NEAR ? "Подойди к нему" : wait))));
        answer.add(new WheelShow.Answer(LOOT, "Залутай сундук и отнеси домой", cannot.isEmpty(), cannot, Wheel.ASKED));
    }

    /** Колесо «Залутай сундук и отнеси домой»: запомнить ближайший ничей сундук у игрока. */
    public static boolean asked(BoryaEntity who, ServerPlayer player) {
        BlockPos found = nearest(player, who);
        if (found == null) {
            return false;
        }

        DungeonLoot task = who.tasks().dungeonLoot();
        task.chest = found;
        task.asked = player.getUUID();
        task.orderedAt = player.serverLevel().getGameTime();
        who.bubble().say2(GOING[who.getRandom().nextInt(GOING.length)]);
        McFriend.LOGGER.info("Боря: колесо — «Залутай сундук» {} для {}", found.toShortString(), player.getName().getString());
        return true;
    }

    @Override
    public UUID doneFor(BoryaEntity who) {
        return this.chest != null ? this.asked : null;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (who.tasks().current() == this) {
            return !this.ended;
        }

        if (who.isSleeping() || who.inFaint() || who.ordered() || !(who.level() instanceof ServerLevel world3)) {
            return false;
        }

        long now2 = world3.getGameTime();
        if (this.chest != null) {
            if (now2 - this.orderedAt <= ORDER_WAITS) {
                return true;
            }

            McFriend.LOGGER.info("Боря: «Залутай сундук» {} — так и не взялся, забыл", this.chest.toShortString());
            this.chest = null;
        }

        HomeMemory.Home home = who.home().home();
        if (this.loot.isEmpty() || home == null || now2 < this.lookIn || !nearHome(who, home)) {
            return false;
        }

        this.lookIn = now2 + LOOK_HOME_EVERY;
        this.store = this.store(who, world3, home);
        if (this.store == null && ++this.homeTries >= HOME_TRIES) {
            McFriend.LOGGER.info("Боря: лут из сундука — дома некуда положить, остаётся в мешке");
            this.forget();
        }

        return this.store != null;
    }

    @Override
    public void begin(BoryaEntity who) {
        this.ended = false;
        this.byChest = false;
        this.moved = false;
        long now2 = who.level().getGameTime();
        if (this.chest != null) {
            this.trip.began2(who, this.chest, now2);
        } else if (this.store != null) {
            this.stores = 1;
            this.trip.began2(who, this.store, now2);
            McFriend.LOGGER.info("Боря: лут из сундука — несу в {}", this.store.toShortString());
        } else {
            this.ended = true;
        }
    }

    @Override
    public void tick(BoryaEntity who) {
        if (this.ended || !(who.level() instanceof ServerLevel world3)) {
            return;
        }

        long now2 = world3.getGameTime();
        BlockPos where = this.chest != null ? this.chest : this.store;
        if (where == null || !world3.isLoaded(where)) {
            this.ended = true;
            return;
        }

        if (this.chest != null && !this.moved && !Colonies.mayTake(who, this.chest)) {
            McFriend.LOGGER.info("Боря: «Залутай сундук» — {} на закрытой земле колонии, не беру", where.toShortString());
            this.trip.stop(who);
            this.notReached();
            return;
        }

        if (!this.byChest) {
            if (this.trip.alongWillReach(who, where, 1.8)) {
                this.trip.stop(who);
                Box.open(world3, where);
                this.opened = where;
                Gaze.eye3(who, Vec3.atCenterOf(where));
                this.byChest = true;
                this.pauseTo = now2 + 10L;
            } else if (this.trip.notLeftPlace(now2)) {
                McFriend.LOGGER.info("Боря: «Залутай сундук» — до {} не дошёл", where.toShortString());
                this.notReached();
            }

            return;
        }

        Gaze.eye3(who, Vec3.atCenterOf(where));
        if (now2 < this.pauseTo) {
            return;
        }

        if (this.moved) {
            this.closeLid(world3);
            if (this.chest != null) {
                this.chest = null;
                this.ended = true;
            } else {
                this.nextStore(who, world3, now2);
            }

            return;
        }

        if (this.chest != null) {
            this.lootChest(who, world3);
        } else {
            this.putAway(who, world3);
        }

        who.swing(InteractionHand.MAIN_HAND);
        this.moved = true;
        this.pauseTo = now2 + 10L;
    }

    private void notReached() {
        if (this.chest == null && this.store != null) {
            this.storesNoRoad.add(this.store);
            if (++this.homeTries >= HOME_TRIES) {
                McFriend.LOGGER.info("Боря: лут из сундука — до хранилищ дома не дойти, остаётся в мешке");
                this.forget();
            }
        }

        this.chest = null;
        this.ended = true;
    }

    private void lootChest(BoryaEntity who, ServerLevel world3) {
        // Перепроверка прямо перед тем, как брать: сундук мог стать чьим-то, пока Боря шёл.
        boolean resumed = !free(world3, who, this.chest);
        if (resumed && !this.unfinished(world3, who, this.chest)) {
            who.bubble().say2(NOT_FREE[who.getRandom().nextInt(NOT_FREE.length)]);
            McFriend.LOGGER.info("Боря: «Залутай сундук» {} — уже не ничей, не трогаю", this.chest.toShortString());
            return;
        }

        Player player = this.asked == null ? null : world3.getPlayerByUUID(this.asked);
        int took = 0;
        boolean left = false;
        for (BlockPos half : this.halves(world3, who, this.chest)) {
            if (world3.getBlockEntity(half) instanceof RandomizableContainerBlockEntity box) {
                GlobalPos key = GlobalPos.of(world3.dimension(), half);
                List<ItemStack> allowed;
                if (free(world3, who, half)) {
                    // Нетронутый: разворачиваю добычу, и вся она - его.
                    box.unpackLootTable(player);
                    allowed = contents(box);
                } else {
                    // Начатый им раньше: только то, что тогда осталось.
                    allowed = this.leftovers.getOrDefault(key, new ArrayList<>());
                }

                took += this.take(who, box, allowed);
                allowed.removeIf(ItemStack::isEmpty);
                if (!stillThere(box, allowed)) {
                    this.leftovers.remove(key);
                } else {
                    this.leftovers.put(key, allowed);
                    left = true;
                }
            }
        }

        McFriend.LOGGER.info("Боря: «Залутай сундук» {}{} — взял {} шт.{}", this.chest.toShortString(), resumed ? " (начатый, остаток)" : "", took,
            left ? ", остальное не влезло, запомнил" : "");
        if (took > 0) {
            who.bubble().say2(TOOK[who.getRandom().nextInt(TOOK.length)]);
            this.homeTries = 0;
            this.storesNoRoad.clear();
            this.lookIn = Long.MIN_VALUE / 2;
            who.cancelGuideHome();
            who.flip("ходить за мной", false);
            who.home2();
        } else if (left) {
            who.bubble().say2(BAG_FULL[who.getRandom().nextInt(BAG_FULL.length)]);
        } else {
            who.bubble().say2(NOTHING[who.getRandom().nextInt(NOTHING.length)]);
        }
    }

    // Из сундука в мешок, только в открытые ячейки мешка (не в ячейки инструментов) и только то, что есть в allowed
    // (взятое оттуда вычитается): сначала считается, сколько влезет, потом столько же снимается с сундука.
    private int take(BoryaEntity who, Container from, List<ItemStack> allowed) {
        Container bag = who.bag();
        int slots = BoryaSkills.bagSlots();
        int took = 0;
        for (int slot = 0; slot < from.getContainerSize(); slot++) {
            ItemStack stack = from.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }

            ItemStack allowance = matching(allowed, stack);
            if (allowance == null) {
                continue;
            }

            ItemStack wanted = stack.copyWithCount(Math.min(stack.getCount(), allowance.getCount()));
            int room = room(bag, slots, wanted);
            if (room <= 0) {
                continue;
            }

            int went = room - intoBag(bag, slots, stack.copyWithCount(room));
            if (went > 0) {
                this.remember(stack.copyWithCount(went));
                stack.shrink(went);
                from.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
                allowance.shrink(went);
                took += went;
            }
        }

        if (took > 0) {
            from.setChanged();
            bag.setChanged();
        }

        return took;
    }

    // Первая непустая запись allowed с тем же предметом, что stack, или null.
    private static ItemStack matching(List<ItemStack> allowed, ItemStack stack) {
        for (ItemStack allowance : allowed) {
            if (!allowance.isEmpty() && ItemStack.isSameItemSameComponents(allowance, stack)) {
                return allowance;
            }
        }

        return null;
    }

    // Лежит ли в сундуке хоть что-то из allowed.
    private static boolean stillThere(Container box, List<ItemStack> allowed) {
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack stack = box.getItem(slot);
            if (!stack.isEmpty() && matching(allowed, stack) != null) {
                return true;
            }
        }

        return false;
    }

    // Копия того, что лежит в сундуке.
    private static List<ItemStack> contents(Container box) {
        List<ItemStack> all = new ArrayList<>();
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack stack = box.getItem(slot);
            if (!stack.isEmpty()) {
                all.add(stack.copy());
            }
        }

        return all;
    }

    private static int room(Container bag, int slots, ItemStack stack) {
        int room = 0;
        for (int slot = 0; slot < slots && room < stack.getCount(); slot++) {
            ItemStack there = bag.getItem(slot);
            if (there.isEmpty()) {
                room += bag.canPlaceItem(slot, stack) ? Math.min(stack.getMaxStackSize(), bag.getMaxStackSize()) : 0;
            } else if (ItemStack.isSameItemSameComponents(there, stack)) {
                room += Math.max(0, Math.min(there.getMaxStackSize(), bag.getMaxStackSize()) - there.getCount());
            }
        }

        return Math.min(room, stack.getCount());
    }

    // Кладёт в первые slots ячеек мешка, возвращает, сколько не легло.
    private static int intoBag(Container bag, int slots, ItemStack stack) {
        for (int slot = 0; slot < slots && !stack.isEmpty(); slot++) {
            ItemStack there = bag.getItem(slot);
            if (!there.isEmpty() && ItemStack.isSameItemSameComponents(there, stack)) {
                int put = Math.min(Math.min(there.getMaxStackSize(), bag.getMaxStackSize()) - there.getCount(), stack.getCount());
                if (put > 0) {
                    there.grow(put);
                    stack.shrink(put);
                }
            }
        }

        for (int slot = 0; slot < slots && !stack.isEmpty(); slot++) {
            if (bag.getItem(slot).isEmpty() && bag.canPlaceItem(slot, stack)) {
                int put = Math.min(Math.min(stack.getMaxStackSize(), bag.getMaxStackSize()), stack.getCount());
                bag.setItem(slot, stack.copyWithCount(put));
                stack.shrink(put);
            }
        }

        return stack.getCount();
    }

    private void remember(ItemStack taken) {
        for (ItemStack known : this.loot) {
            if (ItemStack.isSameItemSameComponents(known, taken)) {
                known.grow(taken.getCount());
                return;
            }
        }

        this.loot.add(taken);
    }

    // Взятое из сундука - в хранилище дома: столько, сколько взял, из ячеек мешка с тем же предметом.
    private void putAway(BoryaEntity who, ServerLevel world3) {
        if (!Excess.whole(who, world3, this.store) || Butchercraft.meatStock(world3, this.store)) {
            return;
        }

        Container box = Storage.container(world3, this.store);
        SlotStore other = box == null ? Storage.handler(world3, this.store) : null;
        if (box == null && other == null) {
            return;
        }

        Container bag = who.bag();
        int placed = 0;
        for (Iterator<ItemStack> each = this.loot.iterator(); each.hasNext(); ) {
            ItemStack wanted = each.next();
            boolean inBag = false;
            for (int slot = 0; slot < BoryaSack.USUALLY2 && !wanted.isEmpty(); slot++) {
                ItemStack there = bag.getItem(slot);
                if (there.isEmpty() || !ItemStack.isSameItemSameComponents(there, wanted)) {
                    continue;
                }

                inBag = true;
                int part = Math.min(there.getCount(), wanted.getCount());
                ItemStack notLaid = box != null ? Excess.inBoxN(box, there.copyWithCount(part)) : other.put(there.copyWithCount(part));
                int laid = part - notLaid.getCount();
                if (laid <= 0) {
                    break;
                }

                there.shrink(laid);
                bag.setItem(slot, there.isEmpty() ? ItemStack.EMPTY : there);
                wanted.shrink(laid);
                placed += laid;
            }

            if (wanted.isEmpty() || !inBag) {
                each.remove();
            }
        }

        if (placed > 0) {
            bag.setChanged();
            if (box != null) {
                box.setChanged();
            }
        }

        McFriend.LOGGER.info("Боря: лут из сундука — положил в {}: {} шт., осталось видов {}", this.store.toShortString(), placed, this.loot.size());
    }

    private void nextStore(BoryaEntity who, ServerLevel world3, long now2) {
        HomeMemory.Home home = who.home().home();
        BlockPos other = this.loot.isEmpty() || home == null || this.stores >= CHESTS_AT_HOME ? null : this.store(who, world3, home);
        if (other == null) {
            if (this.loot.isEmpty()) {
                who.bubble().say2(AT_HOME[who.getRandom().nextInt(AT_HOME.length)]);
            } else {
                McFriend.LOGGER.info("Боря: лут из сундука — не всё разложил, остальное в мешке");
            }

            this.forget();
            this.ended = true;
            return;
        }

        this.stores++;
        this.store = other;
        this.byChest = false;
        this.moved = false;
        this.trip.began2(who, other, now2);
    }

    private void forget() {
        this.loot.clear();
        this.store = null;
        this.homeTries = 0;
        this.storesNoRoad.clear();
    }

    private static boolean nearHome(BoryaEntity who, HomeMemory.Home home) {
        return BoryaBed.inHome(home, who.blockPosition()) || Math.hypot(who.getX() - home.x(), who.getZ() - home.z()) <= 16.0;
    }

    // Как Excess.chest, но для взятого из сундука: хранилище в доме, куда ляжет хоть что-то из него.
    private BlockPos store(BoryaEntity who, ServerLevel world3, HomeMemory.Home home) {
        int cx = Mth.floor(home.x());
        int cz = Mth.floor(home.z());
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(cx - 24, home.lower() - 1, cz - 24, cx + 24, home.top() + 1, cz + 24)) {
            if (this.storesNoRoad.contains(p) || !world3.isLoaded(p) || !BoryaBed.inHome(home, p) || Butchercraft.meatStock(world3, p) || !Excess.storage(who, world3, p, false)) {
                continue;
            }

            double distance = who.distanceToSqr(Vec3.atCenterOf(p));
            if (distance < nearest) {
                Container box = Box.at(world3, p);
                SlotStore other = box == null ? Storage.handler(world3, p) : null;
                if (box != null ? Excess.placeExists(box, this.loot, false) : other != null && Excess.placeExists(other, this.loot)) {
                    best = p.immutable();
                    nearest = distance;
                }
            }
        }

        return best;
    }

    /**
     * Ближайший к игроку ничей или начатый Борей сундук в загруженных чанках, или null. На земле колонии - только там,
     * где ему самому можно ломать и ставить.
     */
    private static BlockPos nearest(ServerPlayer player, BoryaEntity who) {
        ServerLevel world3 = player.serverLevel();
        BlockPos center = player.blockPosition();
        DungeonLoot task = who.tasks().dungeonLoot();
        BlockPos best = null;
        double nearest = (double)AROUND * AROUND;
        for (int cx = center.getX() - AROUND >> 4; cx <= center.getX() + AROUND >> 4; cx++) {
            for (int cz = center.getZ() - AROUND >> 4; cz <= center.getZ() + AROUND >> 4; cz++) {
                LevelChunk piece = world3.getChunkSource().getChunkNow(cx, cz);
                if (piece == null) {
                    continue;
                }

                for (BlockEntity box : piece.getBlockEntities().values()) {
                    BlockPos p = box.getBlockPos();
                    double distance = p.distSqr(center);
                    if (Math.abs(p.getY() - center.getY()) <= HIGHER_LOWER && distance <= nearest && vanilla(box)
                        && who.mine().mayThereTo(who, p) && (free(world3, who, p) || task.unfinished(world3, who, p))
                        && !Colonies.closedTo(who, player.getUUID(), p)) {
                        best = p.immutable();
                        nearest = distance;
                    }
                }
            }
        }

        return best;
    }

    // Только ванильные сундук и бочка: у Lootr и модов свои типы (у Lootr - добыча у каждого игрока своя), их не трогаем.
    private static boolean vanilla(BlockEntity box) {
        return box.getType() == BlockEntityType.CHEST || box.getType() == BlockEntityType.BARREL;
    }

    static boolean free(ServerLevel world3, BoryaEntity who, BlockPos p) {
        RandomizableContainerBlockEntity box = nobodys(world3, who, p);
        if (box == null) {
            return false;
        }

        // getLootTable лут не разворачивает (в отличие от getItem/isEmpty), а таблица лута у сундука - пока его никто
        // не открыл. Открытый не берём (кроме начатого им самим, unfinished): в него игрок мог положить своё.
        return box.getLootTable() != null;
    }

    // Сундук, который он сам развернул и не вынес целиком (leftovers), и в нём ещё лежит что-то из того остатка.
    boolean unfinished(ServerLevel world3, BoryaEntity who, BlockPos p) {
        List<ItemStack> left = this.leftovers.get(GlobalPos.of(world3.dimension(), p));
        RandomizableContainerBlockEntity box = left == null ? null : nobodys(world3, who, p);
        return box != null && box.getLootTable() == null && stillThere(box, left);
    }

    // Ванильный сундук или бочка не в доме, не поставленный игроком, не ловушка и без замка (Lock - чей-то), или null.
    private static RandomizableContainerBlockEntity nobodys(ServerLevel world3, BoryaEntity who, BlockPos p) {
        if (!world3.isLoaded(p) || !(world3.getBlockEntity(p) instanceof RandomizableContainerBlockEntity box) || !vanilla(box)
            || Box.trapped(world3, p) || Placed.of(world3).exists(p) || homeZone(who, p)) {
            return null;
        }

        CompoundTag saved = box.saveWithoutMetadata(world3.registryAccess());
        return !saved.contains("Lock", Tag.TAG_STRING) || saved.getString("Lock").isEmpty() ? box : null;
    }

    private static boolean homeZone(BoryaEntity who, BlockPos p) {
        HomeMemory memory = who.home();
        for (HomeMemory.Home home : new HomeMemory.Home[]{memory.primaryHome(), memory.temporaryHome()}) {
            if (home != null && (BoryaBed.inHome(home, p) || Math.hypot(p.getX() + 0.5 - home.x(), p.getZ() + 0.5 - home.z()) <= HOME_AROUND)) {
                return true;
            }
        }

        for (HomeMemory.OldHome old : memory.old()) {
            if (Math.hypot(p.getX() + 0.5 - old.x(), p.getZ() + 0.5 - old.z()) <= HOME_AROUND) {
                return true;
            }
        }

        return false;
    }

    // Двойной сундук: вторая половина - отдельный сундук, берётся, только если и она ничья или начата им самим.
    private List<BlockPos> halves(ServerLevel world3, BoryaEntity who, BlockPos p) {
        List<BlockPos> halves = new ArrayList<>(List.of(p));
        BlockState state = world3.getBlockState(p);
        if (state.getBlock() instanceof ChestBlock && state.getValue(BlockStateProperties.CHEST_TYPE) != ChestType.SINGLE) {
            Direction other = ChestBlock.getConnectedDirection(state);
            BlockPos half = p.relative(other);
            if (free(world3, who, half) || this.unfinished(world3, who, half)) {
                halves.add(half);
            }
        }

        return halves;
    }

    private void closeLid(ServerLevel world3) {
        if (this.opened != null) {
            Box.close(world3, this.opened);
            this.opened = null;
        }
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended;
    }

    @Override
    public void end(BoryaEntity who) {
        this.trip.stop(who);
        if (who.level() instanceof ServerLevel world3) {
            this.closeLid(world3);
        }

        // Прервали (бой, сон): просьба и то, что нести, остаются - возьмётся снова, когда освободится.
        this.byChest = false;
        this.moved = false;
    }
}
