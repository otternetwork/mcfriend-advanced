package net.donila.friend.task;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.Landscape;
import net.donila.friend.home.Placed;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wheel.WheelAsk;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Колесо «Засыпь эту яму» (навык «Строительство»): игрок смотрит на яму, Боря засыпает её снизу вверх землёй из
 * мешка, а если не хватает - из сундуков дома.
 *
 * <p>Каждый засыпанный блок отмечается в {@link Placed}, как земля, насыпанная игроком: его не копают ни сбор земли
 * ({@code Blocks}/{@code BlockStock}), ни добыча камня ({@code DigsStone}), ни прокладка пути ({@code Route}). Отдельной
 * отметки «поставил Боря» в коде нет (столбы и ступеньки он помнит сам и сам разбирает). Поэтому только земля, без
 * булыжника: земля - {@link Landscape}, и для угадывания дома ({@code HomeGuess}, {@code Presence}, {@code HomeEvents})
 * отмеченная земля не постройка, а отмеченный булыжник стал бы «стеной» дома.
 *
 * <p>Яма - замкнутая выемка в земле или камне: заливка воздуха от дна поднимается слой за слоем, пока не выйдет за
 * края ямы; последний замкнутый слой - уровень краёв. Не берётся: не замкнутое (ровная земля, слишком широкая выемка,
 * пещера без неба над ней, комната с полом из досок), вода или растения внутри, глубже {@link #DEPTH} слоёв, больше
 * {@link #LIMIT} блоков. Просьба не сохраняется: после перезапуска её надо повторить, план пересчитается по яме.
 */
public final class PitFill implements Task {
    public static final String FILL = "яма_засыпь";
    public static final String STOP = "яма_хватит";
    static final int RANK = 13;
    private static final int RADIUS = 6;
    private static final int DEPTH = 6;
    private static final int LIMIT = 96;
    private static final double LOOK = 16.0;
    private static final double REACH = 4.5;
    private static final int STUCK = 400;
    private static final int GIVE_UP = 6000;
    private static final int CHEST_TRIPS = 4;
    private static final int PLACE_PAUSE = 6;
    private static final ResourceLocation ACCEPT = Lines.PIT_ACCEPT;
    private static final ResourceLocation REFUSE = Lines.PIT_REFUSE;
    private static final ResourceLocation TOO_BIG = Lines.PIT_TOO_BIG;
    private static final ResourceLocation TOO_DEEP = Lines.PIT_TOO_DEEP;
    private static final ResourceLocation NEED = Lines.PIT_NEED_BLOCKS;
    private static final ResourceLocation DONE = Lines.PIT_DONE;
    private static final Predicate<ItemStack> MATERIAL = stack -> stack.is(Items.DIRT);

    // Прицел колеса живёт, пока колесо открыто (до 30 с); без колеса (команда) - 5 с, чтобы список и выбор совпали.
    private static final long WHEEL_TARGET = 600L;
    private static final long COMMAND_TARGET = 100L;

    // Осмотр ямы считается один раз на прицел (не на каждый показ списка): пункт колеса серый с его причиной, выбор
    // берёт его же. Нет дна под прицелом - survey тоже null.
    private record Target(BlockPos floor, Survey survey, long when, long until) {
        static Target of(ServerPlayer player, BlockPos floor, long when, long until) {
            return new Target(floor, floor == null ? null : PitFill.survey(player.serverLevel(), floor, player), when, until);
        }
    }

    private static final Map<UUID, Target> TARGETS = new HashMap<>();

    private List<BlockPos> cells;
    private ServerLevel level;
    private long askedAt;
    private int placed;
    private int lastProgress;
    private long nextPlacement;
    private UUID askedBy;
    private BlockPos jumpedOver;
    private long jumpedAt;
    private boolean atChest;
    private int chestTrips;
    private boolean noChest;
    private final ToTheChest toChest = new ToTheChest();
    private final Parcel parcel = new Parcel();

    // --- Колесо ---

    public static void wheel(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer, String wait) {
        if (!BoryaSkills.learned(BoryaSkills.BUILD_UNLOCK)) {
            return;
        }
        PitFill job = borya.tasks().find(PitFill.class);
        if (job == null) {
            return;
        }
        if (job.cells != null) {
            answer.add(new WheelShow.Answer(STOP, "Хватит засыпать", true, "", Wheel.ASKED));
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
                        : (!player.serverLevel().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                            ? "Выключено правило mobGriefing"
                            : notPit(target(player), wait)))));
        answer.add(new WheelShow.Answer(FILL, "Засыпь эту яму", cannot.isEmpty(), cannot, Wheel.ASKED));
    }

    // Почему под прицелом не закрытая яма (те же отказы, что у выбора), или wait - яма подходит.
    private static String notPit(Target target, String wait) {
        if (target.floor() == null) {
            return "Посмотри на дно ямы";
        }
        ResourceLocation refusal = target.survey().refusal();
        if (refusal == null) {
            return wait;
        }
        if (refusal.equals(TOO_BIG)) {
            return "Яма слишком большая";
        }
        return refusal.equals(TOO_DEEP) ? "Яма слишком глубокая" : "Тут не закрытая яма";
    }

    public static boolean isChoice(String id) {
        return FILL.equals(id) || STOP.equals(id);
    }

    public static boolean choice(ServerPlayer player, BoryaEntity borya, String id) {
        PitFill job = borya.tasks().find(PitFill.class);
        if (job == null) {
            return false;
        }
        if (STOP.equals(id)) {
            McFriend.LOGGER.info("Боря: колесо — «Хватит засыпать», {} блоков уже засыпал", job.placed);
            job.clear();
            return true;
        }
        Target target = target(player);
        TARGETS.remove(player.getUUID());
        BlockPos floor = target.floor();
        if (floor == null) {
            return false;
        }
        Survey survey = target.survey();
        borya.eyes().lookedAround2(Vec3.atCenterOf(floor), 30);
        if (survey.refusal() != null) {
            McFriend.LOGGER.info("Боря: колесо — «Засыпь эту яму» у {}: отказ ({})", floor.toShortString(), survey.refusal().getPath());
            say(borya, survey.refusal());
            return true;
        }
        if (survey.cells().stream().anyMatch(cell -> Colonies.closedTo(borya, player.getUUID(), cell))) {
            McFriend.LOGGER.info("Боря: колесо — «Засыпь эту яму» у {}: отказ, земля колонии закрыта", floor.toShortString());
            say(borya, Lines.COLONY_CLOSED);
            return true;
        }
        // Земля - до согласия: иначе «возьмусь» и сразу «нечем засыпать» в одном тике.
        if (count(borya) == 0 && HouseholdChests.foundChest(borya, player.serverLevel(), MATERIAL) == null) {
            McFriend.LOGGER.info("Боря: колесо — «Засыпь эту яму» у {}: отказ, земли нет ни в мешке, ни в сундуках дома",
                floor.toShortString());
            say(borya, NEED);
            return true;
        }
        job.cells = survey.cells();
        job.level = player.serverLevel();
        job.askedAt = job.level.getGameTime();
        job.askedBy = player.getUUID();
        job.placed = 0;
        job.chestTrips = 0;
        job.noChest = false;
        McFriend.LOGGER.info("Боря: колесо — «Засыпь эту яму» у {}: {} блоков, для {}",
            floor.toShortString(), job.cells.size(), player.getName().getString());
        say(borya, ACCEPT);
        return true;
    }

    /**
     * Колесо открылось (пакет {@code WheelAsk}). Прицел запоминается сразу, и пункт колеса и выбор потом берут его же:
     * поворот игрока на сервере может отставать, и без этого пункт был бы активным, а выбор - отказом. Клиент не
     * видел блока под прицелом (небо) - ямы нет.
     */
    public static void opened(ServerPlayer player, long look) {
        long now = player.serverLevel().getGameTime();
        BlockPos floor = look == WheelAsk.NOWHERE ? null : floor(player);
        TARGETS.put(player.getUUID(), Target.of(player, floor, now, now + WHEEL_TARGET));
    }

    /**
     * Прицел этого колеса с осмотром ямы: запомненный при открытии, а без него (команда {@code /borya wheel}) - луч
     * сейчас.
     */
    private static Target target(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        TARGETS.values().removeIf(target -> now < target.when() || now > target.until());
        Target known = TARGETS.get(player.getUUID());
        if (known == null) {
            known = Target.of(player, floor(player), now, now + COMMAND_TARGET);
            TARGETS.put(player.getUUID(), known);
        }
        return known;
    }

    /** Дно ямы под прицелом игрока: блок, на который он смотрит сверху, или дно под стенкой, на которую смотрит. */
    private static BlockPos floor(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 far = eye.add(player.getViewVector(1.0F).scale(LOOK));
        BlockHitResult hit = level.clip(new ClipContext(eye, far, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
        if (hit.getType() != HitResult.Type.BLOCK || !level.isLoaded(hit.getBlockPos())) {
            return null;
        }
        if (hit.getDirection() == Direction.UP) {
            return hit.getBlockPos().immutable();
        }
        BlockPos air = hit.getBlockPos().relative(hit.getDirection());
        for (int down = 0; down <= DEPTH; down++) {
            BlockPos below = air.below(down + 1);
            if (!level.isLoaded(below)) {
                return null;
            }
            if (!level.getBlockState(below).isAir()) {
                return below.immutable();
            }
        }
        return null;
    }

    private static void say(BoryaEntity borya, ResourceLocation kind) {
        borya.said().forgets(kind);
        Remark.say2(borya, kind, null);
    }

    // --- Осмотр ямы ---

    private record Survey(List<BlockPos> cells, ResourceLocation refusal) {
        static Survey refused(ResourceLocation why) {
            return new Survey(List.of(), why);
        }
    }

    private record Layer(Set<BlockPos> cells, boolean closed, boolean tooBig) {
    }

    private static Survey survey(ServerLevel level, BlockPos floor, ServerPlayer player) {
        if (!ground(level, floor) || !level.getBlockState(floor.above()).isAir()) {
            return Survey.refused(REFUSE);
        }
        Set<BlockPos> closed = null;
        for (int rise = 1; rise <= DEPTH; rise++) {
            Layer layer = flood(level, floor, floor.getY() + rise, player);
            if (!layer.closed()) {
                return closed == null ? Survey.refused(REFUSE) : planned(closed);
            }
            if (layer.tooBig()) {
                return Survey.refused(TOO_BIG);
            }
            closed = layer.cells();
        }
        return Survey.refused(TOO_DEEP);
    }

    /** Воздух ямы до высоты {@code rim} включительно; замкнут ли он краями из земли и есть ли над ним небо. */
    private static Layer flood(ServerLevel level, BlockPos floor, int rim, ServerPlayer player) {
        Set<BlockPos> seen = new HashSet<>();
        Set<BlockPos> air = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        BlockPos start = floor.above().immutable();
        queue.add(start);
        seen.add(start);
        boolean edge = false;
        boolean sky = false;
        while (!queue.isEmpty()) {
            BlockPos pos = queue.removeFirst();
            if (!level.isLoaded(pos)) {
                return new Layer(Set.of(), false, false);
            }
            BlockState state = level.getBlockState(pos);
            if (solid(level, pos, state)) {
                edge |= pos.getY() == rim && ground(level, pos);
                continue;
            }
            if (!state.isAir() || Math.abs(pos.getX() - floor.getX()) > RADIUS || Math.abs(pos.getZ() - floor.getZ()) > RADIUS
                    || rim - pos.getY() >= DEPTH || !level.mayInteract(player, pos)) {
                return new Layer(Set.of(), false, false);
            }
            air.add(pos);
            sky |= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) <= rim;
            for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                if (next.getY() > rim) {
                    continue;
                }
                // Пол из досок или плит - это постройка, а не яма.
                if (side == Direction.DOWN && solid(level, next, level.getBlockState(next)) && !ground(level, next)) {
                    return new Layer(Set.of(), false, false);
                }
                if (seen.add(next.immutable())) {
                    queue.addLast(next.immutable());
                }
            }
        }
        return new Layer(air, edge && sky, air.size() > LIMIT);
    }

    private static Survey planned(Set<BlockPos> air) {
        List<BlockPos> order = new ArrayList<>(air);
        order.sort(Comparator.comparingInt(BlockPos::getY));
        return new Survey(List.copyOf(order), null);
    }

    private static boolean solid(ServerLevel level, BlockPos pos, BlockState state) {
        return state.getFluidState().isEmpty() && !state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean ground(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.SAND)
            || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE)
            || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH)
            || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.TERRACOTTA);
    }

    // --- Дело ---

    @Override
    public String name() {
        return "засыпает яму";
    }

    @Override
    public String doing() {
        return this.cells == null ? "" : this.placed + "/" + this.cells.size();
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public UUID doneFor(BoryaEntity who) {
        return this.cells == null ? null : this.askedBy;
    }

    // Землю, набранную для ямы, по дороге на мост и столб не тратит.
    @Override
    public boolean reserves(BoryaEntity who, ItemStack stack) {
        return this.cells != null && MATERIAL.test(stack);
    }

    @Override
    public boolean claims(BoryaEntity who) {
        return this.cells != null && who.level() == this.level && HouseholdChests.mayWork(who) && !who.enemy().alert();
    }

    @Override
    public void begin(BoryaEntity who) {
        this.lastProgress = who.tickCount;
        this.atChest = false;
        this.jumpedOver = null;
        this.parcel.reset();
    }

    @Override
    public void tick(BoryaEntity who) {
        if (this.cells == null || who.level() != this.level) {
            return;
        }
        long now = this.level.getGameTime();
        // Путь к сундуку ограничивает сам ToTheChest.
        if (now - this.askedAt > GIVE_UP || !this.atChest && who.tickCount - this.lastProgress > STUCK) {
            McFriend.LOGGER.info("Боря: засыпка ямы — не вышло (засыпал {} из {}), бросил", this.placed, this.cells.size());
            this.clear();
            return;
        }

        if (this.atChest) {
            ToTheChest.Result result = this.toChest.tick(this.level, who,
                box -> fromChest(box, who.bag(), this.remaining() - count(who)));
            if (result == ToTheChest.Result.GO) {
                return;
            }
            this.atChest = false;
            this.noChest |= result == ToTheChest.Result.NOT_STEPPED_TO;
            this.lastProgress = who.tickCount;
            this.parcel.reset();
            return;
        }

        if (this.jumpedOver != null) {
            this.landOn(who, now);
            return;
        }

        BlockPos cell = this.next(who);
        if (cell == null) {
            McFriend.LOGGER.info("Боря: засыпка ямы — готово, {} блоков", this.placed);
            say(who, DONE);
            this.clear();
            return;
        }

        if (count(who) == 0) {
            BlockPos chest = this.chestTrips < CHEST_TRIPS && !this.noChest ? HouseholdChests.foundChest(who, this.level, MATERIAL) : null;
            if (chest != null) {
                this.chestTrips++;
                this.atChest = true;
                this.toChest.began2(who, chest);
                return;
            }
            McFriend.LOGGER.info("Боря: засыпка ямы — кончилась земля ({} из {})", this.placed, this.cells.size());
            say(who, NEED);
            this.clear();
            return;
        }

        Vec3 center = Vec3.atCenterOf(cell);
        if (who.getEyePosition().distanceTo(center) > REACH) {
            this.parcel.toward(who, cell, center, 1.5);
            return;
        }
        who.stop();
        Gaze.eye3(who, center);
        if (now < this.nextPlacement) {
            return;
        }
        if (who.getBoundingBox().intersects(new AABB(cell))) {
            // Стоит в последней клетке слоя: подпрыгнуть и подложить блок под себя, как при столбе.
            if (who.onGround()) {
                who.getJumpControl().jump();
                this.jumpedOver = cell.immutable();
                this.jumpedAt = now;
            }
            return;
        }
        if (this.place(who, cell)) {
            this.nextPlacement = now + PLACE_PAUSE;
        }
    }

    private void landOn(BoryaEntity who, long now) {
        BlockPos cell = this.jumpedOver;
        Vec3 motion = who.getDeltaMovement();
        who.setDeltaMovement(0.0, motion.y, 0.0);
        who.moveTo(cell.getX() + 0.5, who.getY(), cell.getZ() + 0.5, who.getYRot(), who.getXRot());
        boolean higher = who.getY() >= cell.getY() + 1.0;
        if (!higher && now - this.jumpedAt <= 12L) {
            return;
        }
        this.jumpedOver = null;
        if (this.level.getBlockState(cell).isAir() && this.place(who, cell) && !higher) {
            who.moveTo(cell.getX() + 0.5, cell.getY() + 1.0, cell.getZ() + 0.5, who.getYRot(), who.getXRot());
        }
        this.nextPlacement = now + PLACE_PAUSE;
    }

    /** Нижняя ещё пустая клетка; в нижнем слое сначала те, где Боря не стоит. Чужие клетки (там кто-то стоит) ждут. */
    private BlockPos next(BoryaEntity who) {
        int lowest = Integer.MAX_VALUE;
        for (BlockPos pos : this.cells) {
            if (this.level.isLoaded(pos) && this.level.getBlockState(pos).isAir()) {
                lowest = pos.getY();
                break;
            }
        }
        if (lowest == Integer.MAX_VALUE) {
            return null;
        }
        BlockPos underBorya = null;
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        for (BlockPos pos : this.cells) {
            if (pos.getY() != lowest || !this.level.getBlockState(pos).isAir()) {
                continue;
            }
            if (who.getBoundingBox().intersects(new AABB(pos))) {
                underBorya = pos;
                continue;
            }
            if (!this.level.isUnobstructed(Blocks.DIRT.defaultBlockState(), pos, CollisionContext.empty())) {
                continue;
            }
            double distance = who.distanceToSqr(Vec3.atCenterOf(pos));
            if (distance < nearest) {
                nearest = distance;
                best = pos;
            }
        }
        return best != null ? best : underBorya;
    }

    private boolean place(BoryaEntity who, BlockPos cell) {
        if (Colonies.closed(this.level, cell) || !take(who, Items.DIRT)) {
            return false;
        }
        BlockState state = Blocks.DIRT.defaultBlockState();
        if (!this.level.setBlockAndUpdate(cell, state)) {
            HouseholdChests.placedThing(who, new ItemStack(Items.DIRT));
            return false;
        }
        // Как земля, насыпанная игроком: копать её снова нельзя, постройкой она не считается (см. описание класса).
        Placed.of(this.level).noteDown(cell);
        this.level.playSound(null, cell, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.8F);
        who.swing(InteractionHand.MAIN_HAND);
        this.placed++;
        this.lastProgress = who.tickCount;
        return true;
    }

    // Только обычные ячейки мешка: запас в ячейках для блоков (BoryaSack.BLOCK) - его столбы и выход из ям, его не
    // тратим. Иначе он засыпал бы яму из запаса, а потом копал бы землю на новый запас.

    private static boolean take(BoryaEntity who, Item item) {
        Container bag = who.bag();
        for (int slot = 0; slot < HouseholdChests.SLOT_SACK && slot < bag.getContainerSize(); slot++) {
            ItemStack stack = bag.getItem(slot);
            if (!stack.isEmpty() && stack.is(item)) {
                stack.shrink(1);
                bag.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
                bag.setChanged();
                return true;
            }
        }
        return false;
    }

    private static int count(BoryaEntity who) {
        Container bag = who.bag();
        int count = 0;
        for (int slot = 0; slot < HouseholdChests.SLOT_SACK && slot < bag.getContainerSize(); slot++) {
            ItemStack stack = bag.getItem(slot);
            if (!stack.isEmpty() && MATERIAL.test(stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /**
     * Земля из сундука - только в обычные ячейки мешка ({@code Box.move} положил бы её и в запас блоков). Сколько
     * влезет, считается до переноса; из сундука уходит ровно то, что легло в мешок.
     */
    private static void fromChest(Container box, Container bag, int max) {
        int wanted = max;
        for (int from = 0; from < box.getContainerSize() && wanted > 0; from++) {
            ItemStack source = box.getItem(from);
            if (source.isEmpty() || !MATERIAL.test(source)) {
                continue;
            }
            int slots = Math.min(HouseholdChests.SLOT_SACK, bag.getContainerSize());
            for (int into = 0; into < slots && wanted > 0 && !source.isEmpty(); into++) {
                ItemStack there = bag.getItem(into);
                int room;
                if (there.isEmpty()) {
                    int stack = Math.min(source.getMaxStackSize(), bag.getMaxStackSize());
                    room = bag.canPlaceItem(into, source.copyWithCount(1)) ? stack : 0;
                } else if (ItemStack.isSameItemSameComponents(there, source)) {
                    room = Math.min(there.getMaxStackSize(), bag.getMaxStackSize()) - there.getCount();
                } else {
                    room = 0;
                }
                int moved = Math.min(Math.min(room, wanted), source.getCount());
                if (moved <= 0) {
                    continue;
                }
                if (there.isEmpty()) {
                    bag.setItem(into, source.copyWithCount(moved));
                } else {
                    there.grow(moved);
                    bag.setItem(into, there);
                }
                source.shrink(moved);
                wanted -= moved;
            }
            box.setItem(from, source.isEmpty() ? ItemStack.EMPTY : source);
        }
        if (wanted < max) {
            box.setChanged();
            bag.setChanged();
        }
    }

    private int remaining() {
        int left = 0;
        for (BlockPos pos : this.cells) {
            if (this.level.isLoaded(pos) && this.level.getBlockState(pos).isAir()) {
                left++;
            }
        }
        return left;
    }

    @Override
    public void end(BoryaEntity who) {
        if (this.atChest && who.level() instanceof ServerLevel world3) {
            this.toChest.closes2(world3);
        }
        // Иначе он дойдёт до засыпанной клетки и раскопает её. Чужой поход (приказ, бегство) не трогает.
        if (this.parcel.go2(who)) {
            who.stop();
        }
        this.toChest.stop(who);
        this.atChest = false;
        this.jumpedOver = null;
        this.parcel.reset();
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.cells == null;
    }

    private void clear() {
        this.cells = null;
        this.jumpedOver = null;
    }
}
