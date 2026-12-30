package net.donila.friend.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.box.Storage;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.move.Terrain;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.skills.OpenSkills;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Обход дома (навык {@link BoryaSkills#HOUSE_WALK}): раз в игровой день, днём, когда Боря у дома без дел и рядом
 * игрок, он обходит дом (углы, потом середина) и по дороге осматривает его - по {@link #SCAN} клеток за тик. Из
 * найденного предлагает поправить одно, по порядку: печка с сырьём без топлива, дыра в заборе загона до
 * {@link #HOLE} блоков (звери рядом), спелая грядка (от {@link #RIPE}, если Боря умеет работать на грядках), тёмный
 * угол в доме, где заведутся монстры (если поблизости нет спавнера), забитый сундук. Ответ - на колесе, любой игрок,
 * {@link #ASK_FOR} тиков: без «да» Боря ничего не трогает.
 *
 * <p>Материал (уголь, забор того же дерева, факел) - из мешка, не хватает - из хранилищ дома
 * ({@link CraftStock#storages}), обычным походом к сундуку. Перед делом место проверяется заново; ставит блоки,
 * только если правило mobGriefing включено и игрок, сказавший «да», мог бы там строить. Сундук разбирается целиком в
 * одном тике: одинаковое собирается в стопки, ничего не выходит из сундука; сундук, который кто-то держит открытым,
 * не трогается. День обхода помнится до перезапуска сервера.
 *
 * <p>По мотивам Velcheor137/borya_ai 7de6292/85356ac {@code life/HouseLook}, {@code life/Fence}; исходный код DoNila.
 */
public final class HouseWalk implements Task {
    public static final String YES = "обход_да";
    public static final String NO = "обход_нет";
    static final int RANK = 2;
    static final int SCAN = 400;
    static final int WIDE = 20;
    static final int HIGH = 12;
    static final int RIPE = 3;
    static final int HOLE = 3;
    static final long ASK_FOR = 1200L;
    static final long CHORE_FOR = 2400L;
    static final int POINT_FOR = 300;
    static final int CHEST_VISITS = 3;
    static final double HEARD = 16.0;
    static final double AROUND_HOME = 20.0;
    static final double ANIMALS = 8.0;
    /** Ближе этого игрок с открытым окном контейнера - сундуком пользуются. */
    static final double PLAYER_AT_IT = 8.0;
    /** Ближе этого к спавнеру факел по ворчанию остроликого не предлагает. */
    static final int SPAWNER_NEAR = 16;

    /** Что можно поправить, в порядке важности. */
    enum Kind {
        FURNACE,
        FENCE,
        CROPS,
        DARK,
        CHEST
    }

    private enum Phase {
        WALK,
        FETCH,
        GO,
        ACT
    }

    private record Finding(Kind kind, BlockPos where) {
    }

    /** Дыра в заборе: пустые клетки подряд и забор, которым её заделать. */
    private record Hole(List<BlockPos> cells, Block fence) {
    }

    private final Map<Kind, List<BlockPos>> seen = new EnumMap<>(Kind.class);
    private final TowardTheChest walk = new TowardTheChest(16.0);
    private final ToTheChest chest = new ToTheChest();
    private long walkedDay = -1L;
    private Phase phase = Phase.WALK;
    private boolean ended;
    private List<BlockPos> route = List.of();
    private int point;
    private long pointSince;
    private BlockPos from;
    private BlockPos to;
    private long cursor;
    private long cells;
    private boolean spawner;
    private Finding offer;
    private long offerUntil;
    private Finding chore;
    private long choreUntil;
    private UUID asker;
    private final GlareQuestions glareQuestions = new GlareQuestions();
    private boolean atChest;
    private int chestVisits;
    // Сундук, который не разобрал, потому что его держали открытым, и до какого игрового тика (getGameTime: команда
    // /time его не двигает) о нём больше не спрашивать.
    private BlockPos chestHeldOpen;
    private long chestHeldOpenUntil;

    // --- Колесо ---

    public static void wheel(BoryaEntity borya, List<WheelShow.Answer> answer) {
        HouseWalk job = borya.tasks().find(HouseWalk.class);
        if (job == null || job.offer == null || borya.level().getGameTime() >= job.offerUntil) {
            return;
        }

        answer.add(new WheelShow.Answer(YES, "Да, поправь", true, ""));
        answer.add(new WheelShow.Answer(NO, "Не надо", true, ""));
    }

    public static boolean isChoice(String id) {
        return YES.equals(id) || NO.equals(id);
    }

    public static boolean choice(ServerPlayer player, BoryaEntity borya, String id) {
        HouseWalk job = borya.tasks().find(HouseWalk.class);
        if (job == null || job.offer == null || !(borya.level() instanceof ServerLevel world)) {
            return false;
        }

        Finding asked = job.offer;
        job.offer = null;
        if (NO.equals(id)) {
            McFriend.LOGGER.info("Боря: обход — {} не надо ({})", asked.kind(), player.getName().getString());
            borya.bubble().say2("Ладно, не буду.");
            return true;
        }

        if (!still(world, borya, asked)) {
            borya.bubble().say2("Тут уже всё в порядке.");
            return true;
        }

        if (asked.kind() == Kind.CROPS) {
            // Грядки - дело Farming: та же просьба, что «Поработай на грядках» на колесе.
            // Farming ищет грядки у игрока или середины дома, а найденная может быть дальше: искать у неё.
            borya.askedBed(1200, player.getUUID());
            borya.askedGardenAt(asked.where(), 2400);
            borya.bubble().say2("Сейчас соберу.");
            return true;
        }

        Predicate<ItemStack> need = need(world, asked);
        int count = count(world, asked);
        if (need != null && have(borya, world, need) < count) {
            borya.bubble().say2(switch (asked.kind()) {
                case FURNACE -> "Угля нет ни у меня, ни в сундуках.";
                case FENCE -> "Нечем заделать: нужен такой же забор.";
                default -> "Факелов нет ни у меня, ни в сундуках.";
            });
            return true;
        }

        job.chore = asked;
        job.choreUntil = world.getGameTime() + CHORE_FOR;
        job.asker = player.getUUID();
        McFriend.LOGGER.info("Боря: обход — {} {}: да ({})", asked.kind(), asked.where().toShortString(), player.getName().getString());
        borya.bubble().say2("Сейчас сделаю.");
        return true;
    }

    /**
     * Вопрос о факеле в тёмной клетке дома, на которую ворчит остроликий (FriendsAndFoes): дальше всё как у найденного
     * на обходе - ответ на колесе, факел из мешка или сундука. Дневной обход и его вопрос не сбивает.
     * false - не спросил.
     */
    boolean offerDark(BoryaEntity who, BlockPos where) {
        if (!(who.level() instanceof ServerLevel world)) {
            return false;
        }

        long now = world.getGameTime();
        long today = world.getDayTime() / 24000L;
        HomeMemory.Home home = who.home().primaryHome();
        boolean busy = this.chore != null || this.offer != null && now < this.offerUntil;
        if (busy || home == null || !this.glareQuestions.may(now, today, where) || !BoryaSkills.houseWalk()
            || !calm(who) || !OtherWorld.top(world) || !BoryaBed.inHome(home, where) || Colonies.closed(world, where)
            || !world.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            return false;
        }

        Finding found = new Finding(Kind.DARK, where);
        if (!still(world, who, found) || spawnerNear(world, where) || have(who, world, need(world, found)) < 1
            || !Remark.say2(who, Lines.FAF_GLARE_TORCH, null)) {
            return false;
        }

        this.offer = found;
        this.offerUntil = now + ASK_FOR;
        this.glareQuestions.asked(now, today, where);
        Gaze.eye3(who, Vec3.atCenterOf(where));
        McFriend.LOGGER.info("Боря: остроликий ворчит на тёмное место {}, спрашиваю про факел", where.toShortString());
        return true;
    }

    // Рядом спавнер (ферма монстров): там темно нарочно. Только загруженное, по блокам с данными, а не по всем клеткам.
    private static boolean spawnerNear(ServerLevel world, BlockPos where) {
        for (int x = where.getX() - SPAWNER_NEAR >> 4; x <= where.getX() + SPAWNER_NEAR >> 4; x++) {
            for (int z = where.getZ() - SPAWNER_NEAR >> 4; z <= where.getZ() + SPAWNER_NEAR >> 4; z++) {
                LevelChunk chunk = world.getChunkSource().getChunkNow(x, z);
                if (chunk != null && chunk.getBlockEntities().values().stream().anyMatch(
                    entity -> entity instanceof SpawnerBlockEntity
                        && entity.getBlockPos().closerThan(where, SPAWNER_NEAR))) {
                    return true;
                }
            }
        }

        return false;
    }

    // --- Дело ---

    @Override
    public String name() {
        return "обходит дом";
    }

    @Override
    public String doing() {
        return this.chore != null ? this.chore.kind() + " " + this.chore.where().toShortString() : "";
    }

    @Override
    public int rank() {
        return RANK;
    }

    /** Поправить найденное - просьба того, кто сказал «да»; сам обход - своё дело. */
    @Override
    public UUID doneFor(BoryaEntity who) {
        return this.chore == null ? null : this.asker;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world)) {
            return false;
        }

        long now = world.getGameTime();
        if (this.chore != null) {
            if (now >= this.choreUntil || !BoryaSkills.houseWalk()) {
                this.chore = null;
                return false;
            }

            return calm(who);
        }

        if (this.offer != null) {
            if (now < this.offerUntil) {
                return false;
            }

            this.offer = null;
        }

        if (!BoryaSkills.houseWalk() || who.tickCount % 40 != 0) {
            return false;
        }

        long time = world.getDayTime() % 24000L;
        HomeMemory.Home home = who.home().primaryHome();
        return world.getDayTime() / 24000L != this.walkedDay && time >= 1000L && time <= 11000L && home != null && OtherWorld.top(world)
            && Math.hypot(home.x() - who.getX(), home.z() - who.getZ()) <= AROUND_HOME && calm(who)
            && HouseholdChests.playerNearby(who, HEARD) != null;
    }

    // Без дел (как у Supplies), ни драки, ни обиды, мешок не переполнен.
    private static boolean calm(BoryaEntity who) {
        return HouseholdChests.mayWork(who) && !who.isPassenger() && !who.enemy().alert() && !who.angry() && !who.hasBagOverflow();
    }

    @Override
    public void begin(BoryaEntity who) {
        ServerLevel world = (ServerLevel)who.level();
        long now = world.getGameTime();
        this.ended = false;
        this.atChest = false;
        this.chestVisits = 0;
        this.walk.anew(now);
        if (this.chore != null) {
            Predicate<ItemStack> need = need(world, this.chore);
            this.phase = need != null && HouseholdChests.howManyInSack(who, need) < count(world, this.chore) ? Phase.FETCH : Phase.GO;
            return;
        }

        HomeMemory.Home home = who.home().primaryHome();
        this.walkedDay = world.getDayTime() / 24000L;
        this.seen.clear();
        this.spawner = false;
        int wide = Math.min(WIDE, (int)Math.ceil(Math.max(reach(home.cornerX(), home.x()), reach(home.cornerZ(), home.z()))) + 6);
        int low = home.lower() - 1;
        this.from = BlockPos.containing(home.x() - wide, low, home.z() - wide);
        this.to = BlockPos.containing(home.x() + wide, Math.min(low + HIGH, home.top() + 2), home.z() + wide);
        this.cells = (long)(this.to.getX() - this.from.getX() + 1) * (this.to.getZ() - this.from.getZ() + 1) * (this.to.getY() - this.from.getY() + 1);
        this.cursor = 0L;
        this.route = route(world, who, home);
        this.point = 0;
        this.pointSince = now;
        this.phase = Phase.WALK;
        McFriend.LOGGER.info("Боря: обход — начал, {} точек, {} клеток", this.route.size(), this.cells);
        who.bubble().say2("Пойду обойду дом, посмотрю, всё ли в порядке.");
    }

    private static double reach(float[] corners, double middle) {
        double most = 6.0;
        for (float one : corners == null ? new float[0] : corners) {
            most = Math.max(most, Math.abs(one - middle));
        }

        return most;
    }

    // Углы дома (чуть ближе к середине, чтобы не за стеной), потом середина: где там можно стоять.
    private static List<BlockPos> route(ServerLevel world, BoryaEntity who, HomeMemory.Home home) {
        List<BlockPos> points = new ArrayList<>();
        float[] xs = home.cornerX() == null ? new float[0] : home.cornerX();
        float[] zs = home.cornerZ() == null ? new float[0] : home.cornerZ();
        for (int i = 0; i < Math.min(xs.length, zs.length); i++) {
            BlockPos spot = standable(world, who, home, home.x() + (xs[i] - home.x()) * 0.6, home.z() + (zs[i] - home.z()) * 0.6);
            if (spot != null) {
                points.add(spot);
            }
        }

        BlockPos middle = standable(world, who, home, home.x(), home.z());
        if (middle != null) {
            points.add(middle);
        }

        return points;
    }

    private static BlockPos standable(ServerLevel world, BoryaEntity who, HomeMemory.Home home, double x, double z) {
        BlockPos column = BlockPos.containing(x, home.lower() + 2, z);
        for (int off = 0; off <= 6; off++) {
            for (BlockPos cell : List.of(column.above(off), column.below(off))) {
                if (world.isLoaded(cell) && Terrain.standable(world, cell, who.getBbHeight())) {
                    return cell.immutable();
                }
            }
        }

        return null;
    }

    @Override
    public void tick(BoryaEntity who) {
        if (this.ended || !(who.level() instanceof ServerLevel world)) {
            return;
        }

        long now = world.getGameTime();
        switch (this.phase) {
            case WALK -> this.walkAround(who, world, now);
            case FETCH -> this.fetch(who, world);
            case GO -> this.goToChore(who, world, now);
            case ACT -> this.act(who, world);
        }
    }

    private void walkAround(BoryaEntity who, ServerLevel world, long now) {
        HomeMemory.Home home = who.home().primaryHome();
        if (home == null) {
            this.ended = true;
            return;
        }

        this.scan(world, home);
        if (this.point < this.route.size()) {
            BlockPos target = this.route.get(this.point);
            if (this.walk.alongWillReach(who, target, 1.5) || now - this.pointSince > POINT_FOR || this.walk.notLeftPlace(now)) {
                this.walk.stop(who);
                this.point++;
                this.pointSince = now;
                this.walk.anew(now);
            }

            return;
        }

        if (this.cursor < this.cells) {
            return;
        }

        this.ended = true;
        Finding found = this.choose(world, who, home);
        if (found == null) {
            McFriend.LOGGER.info("Боря: обход — всё в порядке");
            who.bubble().say2("Дома всё в порядке.");
            return;
        }

        this.offer = found;
        this.offerUntil = now + ASK_FOR;
        McFriend.LOGGER.info("Боря: обход — нашёл {} у {}, спрашиваю", found.kind(), found.where().toShortString());
        Gaze.eye3(who, Vec3.atCenterOf(found.where()));
        who.bubble().say2(switch (found.kind()) {
            case FURNACE -> "В печке лежит, что плавить, а топить нечем. Подложить угля?";
            case FENCE -> "В заборе дыра, звери разбегутся. Заделать?";
            case CROPS -> "Грядка поспела. Собрать?";
            case DARK -> "Дома угол тёмный, там монстры заведутся. Поставить факел?";
            case CHEST -> "Сундук забит. Разобрать?";
        });
    }

    private void scan(ServerLevel world, HomeMemory.Home home) {
        int wx = this.to.getX() - this.from.getX() + 1;
        int wz = this.to.getZ() - this.from.getZ() + 1;
        for (int i = 0; i < SCAN && this.cursor < this.cells; i++, this.cursor++) {
            BlockPos p = this.from.offset((int)(this.cursor % wx), (int)(this.cursor / wx / wz), (int)(this.cursor / wx % wz));
            if (world.isLoaded(p)) {
                Kind kind = look(world, home, p, world.getBlockState(p));
                if (kind != null) {
                    this.seen.computeIfAbsent(kind, key -> new ArrayList<>()).add(p);
                }
            }
        }
    }

    private Kind look(ServerLevel world, HomeMemory.Home home, BlockPos p, BlockState state) {
        if (state.is(Blocks.SPAWNER)) {
            this.spawner = true;
            return null;
        } else if (state.isAir()) {
            if (hole(world, p) != null && animals(world, p)) {
                return Kind.FENCE;
            }

            return dark(world, p) && BoryaBed.inHome(home, p) ? Kind.DARK : null;
        } else if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            return Kind.CROPS;
        } else if (AnyFurnace.block(state)) {
            return coldFurnace(world, p) ? Kind.FURNACE : null;
        } else if (chestLike(state)) {
            Container box = Storage.container(world, p);
            return box != null && full(box) && compact(box, false) > 0 ? Kind.CHEST : null;
        }

        return null;
    }

    private Finding choose(ServerLevel world, BoryaEntity who, HomeMemory.Home home) {
        if (this.spawner) {
            // Ферма монстров на спавнере: там темно нарочно.
            this.seen.remove(Kind.DARK);
        }

        if (this.seen.getOrDefault(Kind.CROPS, List.of()).size() < RIPE || !OpenSkills.garden()) {
            this.seen.remove(Kind.CROPS);
        }

        if (!world.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            this.seen.remove(Kind.FENCE);
            this.seen.remove(Kind.DARK);
        }

        List<BlockPos> chests = this.seen.get(Kind.CHEST);
        if (chests != null && this.chestHeldOpen != null && world.getGameTime() < this.chestHeldOpenUntil) {
            // Об этом сундуке уже спросил, а разобрать не дали: раз за день хватит.
            chests.remove(this.chestHeldOpen);
        }

        for (Kind kind : Kind.values()) {
            List<BlockPos> where = this.seen.get(kind);
            if (where != null && !where.isEmpty()) {
                // Ближнее к середине дома.
                BlockPos middle = BlockPos.containing(home.x(), home.lower() + 2, home.z());
                return new Finding(kind, where.stream().min(Comparator.comparingDouble(p -> p.distSqr(middle))).orElseThrow());
            }
        }

        return null;
    }

    // ---- материал ----

    /** Что нужно на дело; null - ничего. */
    private static Predicate<ItemStack> need(ServerLevel world, Finding what) {
        return switch (what.kind()) {
            case FURNACE -> HouseWalk::coal;
            case FENCE -> {
                Hole hole = hole(world, what.where());
                Item fence = hole == null ? Items.AIR : hole.fence().asItem();
                yield stack -> CraftStock.plain(stack) && stack.is(fence) && fence != Items.AIR;
            }
            case DARK -> stack -> CraftStock.plain(stack) && stack.is(Items.TORCH);
            default -> null;
        };
    }

    private static int count(ServerLevel world, Finding what) {
        return switch (what.kind()) {
            case FURNACE -> 1;
            case FENCE -> {
                Hole hole = hole(world, what.where());
                yield hole == null ? 1 : hole.cells().size();
            }
            default -> 1;
        };
    }

    private static boolean coal(ItemStack stack) {
        return CraftStock.plain(stack) && (stack.is(Items.COAL) || stack.is(Items.CHARCOAL));
    }

    // В мешке и в хранилищах дома.
    private static int have(BoryaEntity who, ServerLevel world, Predicate<ItemStack> need) {
        int all = HouseholdChests.howManyInSack(who, need);
        for (BlockPos where : CraftStock.storages(who, world)) {
            Container box = Box.at(world, where);
            for (int slot = 0; box != null && slot < box.getContainerSize(); slot++) {
                ItemStack stack = box.getItem(slot);
                if (!stack.isEmpty() && need.test(stack)) {
                    all += stack.getCount();
                }
            }
        }

        return all;
    }

    private void fetch(BoryaEntity who, ServerLevel world) {
        Predicate<ItemStack> need = need(world, this.chore);
        int want = need == null ? 0 : count(world, this.chore) - HouseholdChests.howManyInSack(who, need);
        if (want <= 0) {
            this.phase = Phase.GO;
            this.walk.anew(world.getGameTime());
            return;
        }

        if (!this.atChest) {
            BlockPos where = null;
            for (BlockPos storage : CraftStock.storages(who, world)) {
                Container box = Box.at(world, storage);
                if (box != null && Box.has(box, need)) {
                    where = storage;
                    break;
                }
            }

            if (where == null || ++this.chestVisits > CHEST_VISITS) {
                this.fail(who, "в сундуках не нашёл, что нужно");
                return;
            }

            this.chest.began2(who, where);
            this.atChest = true;
        }

        final int howMany = want;
        ToTheChest.Result result = this.chest.tick(world, who, box -> {
            int moved = Box.move(box, who.bag(), need, howMany);
            McFriend.LOGGER.info("Боря: обход — взял из сундука {} шт.", moved);
        });
        if (result == ToTheChest.Result.READY) {
            this.atChest = false;
        } else if (result == ToTheChest.Result.NOT_STEPPED_TO) {
            this.chest.closes2(world);
            this.atChest = false;
            this.fail(who, "до сундука не дошёл");
        }
    }

    private void goToChore(BoryaEntity who, ServerLevel world, long now) {
        if (this.walk.alongWillReach(who, this.chore.where(), 2.5)) {
            this.walk.stop(who);
            this.phase = Phase.ACT;
            return;
        }

        if (this.walk.notLeftPlace(now)) {
            this.fail(who, "не дошёл");
        }
    }

    private void act(BoryaEntity who, ServerLevel world) {
        Finding what = this.chore;
        this.chore = null;
        this.ended = true;
        Gaze.eye3(who, Vec3.atCenterOf(what.where()));
        if (!still(world, who, what)) {
            who.bubble().say2("Тут уже всё в порядке.");
            return;
        }

        String said = switch (what.kind()) {
            case FURNACE -> this.feedFurnace(who, world, what.where());
            case FENCE -> this.mendFence(who, world, what.where());
            case DARK -> this.putTorch(who, world, what.where());
            case CHEST -> this.sortChest(who, world, what.where());
            case CROPS -> "";
        };
        if (!said.isEmpty()) {
            who.swing(InteractionHand.MAIN_HAND);
            who.bubble().say2(said);
        }
    }

    private void fail(BoryaEntity who, String why) {
        McFriend.LOGGER.info("Боря: обход — бросил {}: {}", this.chore == null ? "" : this.chore.kind(), why);
        this.chore = null;
        this.ended = true;
        who.bubble().say2("Не вышло, извини.");
    }

    // ---- дела ----

    private String feedFurnace(BoryaEntity who, ServerLevel world, BlockPos p) {
        Container furnace = AnyFurnace.at(world, p, RecipeType.SMELTING, RecipeType.SMOKING, RecipeType.BLASTING);
        if (furnace == null || FurnaceWork.playerAtIt(world, p)) {
            return "";
        }

        // На всё, что лежит: уголь - восемь вещей, не больше стопки в восемь.
        int coals = Math.min(8, (furnace.getItem(Furnace.ENTRANCE).getCount() + 7) / 8);
        ItemStack like = ItemStack.EMPTY;
        for (int slot = 0; slot < who.bag().getContainerSize() && like.isEmpty(); slot++) {
            if (coal(who.bag().getItem(slot))) {
                like = who.bag().getItem(slot).copyWithCount(1);
            }
        }

        if (like.isEmpty() || !furnace.getItem(Furnace.FUEL).isEmpty() || !furnace.canPlaceItem(Furnace.FUEL, like)) {
            return "";
        }

        ItemStack fuel = Toss.take(who.bag(), like, coals);
        if (fuel.isEmpty()) {
            return "";
        }

        furnace.setItem(Furnace.FUEL, fuel);
        furnace.setChanged();
        McFriend.LOGGER.info("Боря: обход — подложил в печку {} {} × {}", p.toShortString(), fuel.getItem(), fuel.getCount());
        return "Подложил угля, пусть плавится.";
    }

    private String mendFence(BoryaEntity who, ServerLevel world, BlockPos p) {
        Hole hole = hole(world, p);
        if (hole == null || !this.mayBuild(world, hole.cells())) {
            return "";
        }

        int put = 0;
        for (BlockPos cell : hole.cells()) {
            BlockState state = Block.updateFromNeighbourShapes(hole.fence().defaultBlockState(), world, cell);
            if (world.isEmptyBlock(cell) && world.getEntities(null, new AABB(cell)).isEmpty() && state.canSurvive(world, cell)
                && !Toss.take(who.bag(), new ItemStack(hole.fence()), 1).isEmpty()) {
                this.place(who, world, cell, state);
                put++;
            }
        }

        McFriend.LOGGER.info("Боря: обход — заделал забор {}: {} из {}", p.toShortString(), put, hole.cells().size());
        return put > 0 ? "Заделал дыру в заборе." : "";
    }

    private String putTorch(BoryaEntity who, ServerLevel world, BlockPos p) {
        BlockState torch = Blocks.TORCH.defaultBlockState();
        // Остроликий висит у самого тёмного места: факелу он не мешает, остальные мобы и игроки - как раньше.
        boolean occupied = !world.getEntities((Entity)null, new AABB(p),
            entity -> !FriendsAndFoes.glare(entity)).isEmpty();
        if (!this.mayBuild(world, List.of(p)) || !world.isEmptyBlock(p) || occupied || !torch.canSurvive(world, p)
            || Toss.take(who.bag(), new ItemStack(Items.TORCH), 1).isEmpty()) {
            return "";
        }

        this.place(who, world, p, torch);
        McFriend.LOGGER.info("Боря: обход — поставил факел {}", p.toShortString());
        return "Поставил факел, теперь светло.";
    }

    private String sortChest(BoryaEntity who, ServerLevel world, BlockPos p) {
        Container box = Storage.container(world, p);
        if (box == null || !chestLike(world.getBlockState(p))) {
            return "";
        }

        if (containerOpenNear(world, p)) {
            this.chestHeldOpen = p.immutable();
            this.chestHeldOpenUntil = world.getGameTime() + 24000L;
            McFriend.LOGGER.info("Боря: обход — сундук {} держат открытым, не трогаю и сегодня не спрошу", p.toShortString());
            return "";
        }

        int freed = compact(box, true);
        McFriend.LOGGER.info("Боря: обход — разобрал сундук {}, ячеек освободилось {}", p.toShortString(), freed);
        return freed > 0 ? "Разобрал сундук, места стало больше." : "";
    }

    private boolean mayBuild(ServerLevel world, List<BlockPos> where) {
        Player player = this.asker == null ? null : world.getPlayerByUUID(this.asker);
        if (!world.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            return false;
        }

        for (BlockPos p : where) {
            if (!world.getWorldBorder().isWithinBounds(p) || Colonies.closed(world, p) || player != null && !world.mayInteract(player, p)) {
                return false;
            }
        }

        return true;
    }

    private void place(BoryaEntity who, ServerLevel world, BlockPos p, BlockState state) {
        world.setBlock(p, state, 3);
        world.playSound(null, p, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.8F);
        world.gameEvent(GameEvent.BLOCK_PLACE, p, GameEvent.Context.of(who, state));
    }

    // ---- что видно ----

    /** Находка ещё на месте (печка всё так же без топлива, дыра не заделана...). */
    private static boolean still(ServerLevel world, BoryaEntity who, Finding what) {
        BlockPos p = what.where();
        if (!world.isLoaded(p)) {
            return false;
        }

        BlockState state = world.getBlockState(p);
        return switch (what.kind()) {
            case FURNACE -> coldFurnace(world, p);
            case FENCE -> hole(world, p) != null;
            case CROPS -> true;
            case DARK -> state.isAir() && dark(world, p);
            case CHEST -> {
                Container box = chestLike(state) ? Storage.container(world, p) : null;
                yield box != null && compact(box, false) > 0;
            }
        };
    }

    // Сырьё лежит, огня нет, топлива нет, выход не забит; и печь его правда плавит (обычная, коптильня, плавильная,
    // модовая, что жарит как они - AnyFurnace).
    private static boolean coldFurnace(ServerLevel world, BlockPos p) {
        Container furnace = AnyFurnace.at(world, p, RecipeType.SMELTING, RecipeType.SMOKING, RecipeType.BLASTING);
        if (furnace == null) {
            return false;
        }

        ItemStack entrance = furnace.getItem(Furnace.ENTRANCE);
        ItemStack exit = furnace.getItem(Furnace.EXIT);
        if (entrance.isEmpty() || !furnace.getItem(Furnace.FUEL).isEmpty() || AnyFurnace.lit(world, p, furnace)
            || !exit.isEmpty() && exit.getCount() >= exit.getMaxStackSize()) {
            return false;
        }

        RecipeType<? extends AbstractCookingRecipe> type = AnyFurnace.kind(furnace);
        return type != null && world.getRecipeManager().getRecipeFor(type, new SingleRecipeInput(entrance.copyWithCount(1)), world).isPresent();
    }

    // Темно и днём, монстру есть где встать.
    private static boolean dark(ServerLevel world, BlockPos p) {
        return world.getBrightness(LightLayer.BLOCK, p) == 0 && world.getBrightness(LightLayer.SKY, p) == 0
            && world.getBlockState(p.below()).isFaceSturdy(world, p.below(), Direction.UP) && world.getBlockState(p.above()).isAir();
    }

    private static boolean animals(ServerLevel world, BlockPos p) {
        return !world.getEntitiesOfClass(Animal.class, new AABB(p).inflate(ANIMALS), animal -> !animal.isVehicle()).isEmpty();
    }

    /**
     * Дыра, которая начинается с этой клетки: столб забора (или калитка) с одной стороны, до {@link #HOLE} пустых
     * клеток на твёрдом подряд, столб с другой; заделать - забором одного из столбов. null - не дыра или заделать нечем
     * (с обеих сторон калитки).
     */
    private static Hole hole(ServerLevel world, BlockPos p) {
        for (Direction way : List.of(Direction.EAST, Direction.SOUTH)) {
            BlockPos before = p.relative(way.getOpposite());
            if (!world.isLoaded(before) || !post(world.getBlockState(before))) {
                continue;
            }

            List<BlockPos> cells = new ArrayList<>();
            BlockPos at = p;
            while (cells.size() < HOLE && world.isLoaded(at) && world.isEmptyBlock(at)
                && world.getBlockState(at.below()).isFaceSturdy(world, at.below(), Direction.UP)) {
                cells.add(at.immutable());
                at = at.relative(way);
            }

            if (cells.isEmpty() || !world.isLoaded(at) || !post(world.getBlockState(at))) {
                continue;
            }

            Block fence = world.getBlockState(before).getBlock() instanceof FenceBlock ? world.getBlockState(before).getBlock()
                : world.getBlockState(at).getBlock() instanceof FenceBlock ? world.getBlockState(at).getBlock() : null;
            if (fence != null) {
                return new Hole(List.copyOf(cells), fence);
            }
        }

        return null;
    }

    private static boolean post(BlockState state) {
        return state.getBlock() instanceof FenceBlock || state.getBlock() instanceof FenceGateBlock;
    }

    // Обычный сундук или бочка (не ловушка): у таких Container без особых правил для клеток.
    private static boolean chestLike(BlockState state) {
        return state.getBlock() instanceof ChestBlock && !(state.getBlock() instanceof TrappedChestBlock) || state.getBlock() instanceof BarrelBlock;
    }

    /** Забит: пустых клеток не больше одной на 27. */
    static boolean full(Container box) {
        int empty = 0;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            empty += box.getItem(slot).isEmpty() ? 1 : 0;
        }

        return empty <= box.getContainerSize() / 27;
    }

    // Чьё окно открыто, у меню не спросить: любой игрок рядом с открытым окном контейнера.
    private static boolean containerOpenNear(ServerLevel world, BlockPos p) {
        Vec3 center = Vec3.atCenterOf(p);
        for (ServerPlayer player : world.players()) {
            if (!player.isSpectator() && player.containerMenu != player.inventoryMenu && player.distanceToSqr(center) <= PLAYER_AT_IT * PLAYER_AT_IT) {
                return true;
            }
        }

        return false;
    }

    /**
     * Собрать одинаковое в стопки и разложить по id: сколько клеток освободится. write - false: только посчитать.
     * Новое содержимое собирается из копий, сумма каждой вещи та же; потом все клетки пишутся разом, в одном тике.
     */
    static int compact(Container box, boolean write) {
        List<ItemStack> merged = new ArrayList<>();
        int before = 0;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack stack = box.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }

            before++;
            ItemStack rest = stack.copy();
            for (ItemStack one : merged) {
                if (ItemStack.isSameItemSameComponents(one, rest)) {
                    int part = Math.min(rest.getCount(), Math.min(one.getMaxStackSize(), box.getMaxStackSize(one)) - one.getCount());
                    if (part > 0) {
                        one.grow(part);
                        rest.shrink(part);
                    }
                }

                if (rest.isEmpty()) {
                    break;
                }
            }

            if (!rest.isEmpty()) {
                merged.add(rest);
            }
        }

        int freed = before - merged.size();
        if (!write || freed <= 0) {
            return freed;
        }

        merged.sort(Comparator.comparing((ItemStack one) -> BuiltInRegistries.ITEM.getKey(one.getItem()).toString())
            .thenComparing(ItemStack::getCount, Comparator.reverseOrder()));
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            box.setItem(slot, slot < merged.size() ? merged.get(slot) : ItemStack.EMPTY);
        }

        box.setChanged();
        return freed;
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended;
    }

    @Override
    public void end(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world && this.atChest) {
            this.chest.closes2(world);
            this.chest.stop(who);
        }

        this.atChest = false;
        this.walk.stop(who);
    }
}
