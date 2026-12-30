package net.donila.friend.task;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.box.Storage;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.FakePlayers;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.move.Snapshot;
import net.donila.friend.wood.Request;
import net.donila.friend.wood.Trees;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

// Земля колоний MineColonies (Forge 1.20.1, NeoForge 1.21.1). Внутри колонии Боря не рубит, не копает, не ставит и не
// ломает блоки, если правила колонии (IPermissions) не дают ломать (BREAK_BLOCKS) и ставить (PLACE_BLOCKS) сразу тому,
// для кого он это делает (ColonyPerson): давшему заказ (Task.doneFor), а в своём деле - хозяину его дома. Спрашиваем по
// UUID: где этот человек и в игре ли он, неважно, и кто ещё стоит рядом - тоже. Нет дома или его хозяин не записан -
// считается позвавший «Иди за мной» (BoryaEntity.caller), а нет и его - неясно, чьи права, и земля колонии закрыта.
// Колонию по куску спрашиваем на потоке сервера раз в REFRESH тиков для кусков вокруг Бори - сразу для всех, для кого
// у него есть дела, - и помним закрытое каждому (ClosedChunks). Дело сменилось - меняется только набор (judgeFor), API
// спрашиваем лишь о новом человеке. claims чужого дела судится с правами его человека (claims).
// Действующий набор пишем неизменяемым на мир: путь ищется в другом потоке (Snapshot), он читает только набор. Борь
// может быть несколько: набор на мир закрывает кусок, пока он закрыт хоть одному Боре - кто спрашивает, по миру или
// снимку не узнать. Где Боря известен (closed(who, pos), ColonyBreakGuard), - только его набор.
// Закрытый кусок для Бори - неломаемый (Breaking.ticks), туда он не кладёт мост (Moves), рабочие дела там не берёт
// (allows), деревья в нём не выбирает (Wood), а Level.destroyBlock от его имени там отменяется (mixin/ColonyBreakGuard).
// Данных колонии не меняем: только чтение. Всё через отражение (ColonyRights); если API не нашлось - одна строка в лог,
// и колонии не учитываются. Нашлось, но на вопрос ответило ошибкой - закрытое остаётся закрытым, как было известно,
// строка в лог не чаще раза в WARN_EVERY, и через REFRESH тиков спрашиваем снова.
// Жители, гости и наёмники - свои (тег mcfriend:friendly, OwnedMobs.truce), хижины, стеллажи и
// склады - не его хранилище (mcfriend:not_storage). Хижины, ленты стройки, путевые точки, ворота, флаги и прочие
// блоки колонии из тега mcfriend:never_break Боря не ломает нигде, даже если ему можно (Breaking.ticks, ColonyBreakGuard).
public final class Colonies implements FriendModule {
    public static final String ID = "minecolonies";
    /** Блоки, которые Боря не ломает никогда и нигде. Датапак может дополнить. */
    private static final TagKey<Block> NEVER_BREAK = TagKey.create(Registries.BLOCK, McFriend.id("never_break"));
    private static final int REFRESH = 40;
    private static final int RADIUS = 6;
    /** Дальше стольких кусков от места последнего опроса - телепорт: опрос сразу. */
    private static final int MOVED = 2;
    private static final double PLAYER_RANGE = 32.0;
    /** Действующий набор мира: закрытое хоть одному Боре в его нынешнем деле. */
    private static final Map<ResourceKey<Level>, LongSet> CLOSED = new ConcurrentHashMap<>();
    /** Что закрыто вокруг каждого Бори и кому. Только поток сервера; нет API - пусто. */
    private static final Map<BoryaEntity, ClosedChunks> OWN = new WeakHashMap<>();
    private static ColonyRights api;
    private static boolean lookedUp;
    /** Модуль включён и сервер запущен. */
    private static boolean running;
    /** Об ошибке API говорим в лог не чаще: рядом с одним Борей оно может падать, а рядом с другим отвечать. */
    private static final long WARN_EVERY = 12000L;
    /** Игровое время, раньше которого об ошибке API снова не говорим. */
    private static long nextWarning;

    public static void register() {
        FriendModules.register(ID, ID, Colonies::new);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void serverStarted() {
        CLOSED.clear();
        OWN.clear();
        nextWarning = 0L;
        running = true;
    }

    @Override
    public void tick(BoryaEntity borya) {
        ClosedChunks own = OWN.get(borya);
        if (own != null && borya.level() instanceof ServerLevel world && IntegrationWorld.interval(borya, REFRESH)) {
            OWN.keySet().removeIf(BoryaEntity::isRemoved);
            ask(world, borya, own);
        }
    }

    /**
     * До дел, каждый тик: в первый тик после загрузки, смены мира и телепорта опрос идёт сразу, а не через REFRESH -
     * иначе до него вся земля колоний была бы открыта. Как и сам модуль, только в обычном мире.
     */
    static void arrive(BoryaEntity who) {
        if (!running || !(who.level() instanceof ServerLevel world)) {
            return;
        }

        int chunkX = who.blockPosition().getX() >> 4;
        int chunkZ = who.blockPosition().getZ() >> 4;
        ClosedChunks own = OWN.get(who);
        if (own != null) {
            if (own.movedFrom(chunkX, chunkZ, MOVED)) {
                ask(world, who, own);
            }
        } else if (OtherWorld.top(world) && api() != null) {
            // До первого удачного опроса ему закрыто то, что вокруг уже закрыто: иначе его открыл бы опрос другого.
            own = new ClosedChunks(ClosedChunks.around(closedChunks(world), chunkX, chunkZ, RADIUS));
            OWN.put(who, own);
            ask(world, who, own);
        }
    }

    private static void ask(ServerLevel world, BoryaEntity who, ClosedChunks own) {
        refresh(world, who, own, persons(who));
        own.turnTo(person(who, who.tasks().current()));
        publish(world, who, own);
    }

    /** Закрытые куски мира: для Snapshot. Пустой набор, когда колоний нет или модуль выключен. */
    public static LongSet closedChunks(Level level) {
        LongSet closed = CLOSED.get(level.dimension());
        return closed == null ? LongSets.EMPTY_SET : closed;
    }

    /** Клетка в колонии, где Боре нельзя работать. level - мир сервера или снимок для поиска пути; иначе - нет. */
    public static boolean closed(BlockGetter level, BlockPos pos) {
        LongSet closed = level instanceof Snapshot snapshot ? snapshot.closedColonies()
            : level instanceof Level world ? closedChunks(world) : LongSets.EMPTY_SET;
        return !closed.isEmpty() && closed.contains(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
    }

    /** То же для этого Бори в его нынешнем деле, без наборов других Борь. */
    public static boolean closed(BoryaEntity who, BlockPos pos) {
        ClosedChunks own = OWN.get(who);
        return own != null && contains(own.current(), pos) && !ownWall(who, pos);
    }

    /** Выбираясь из своей шахты, он и на закрытой земле ломает то, чем сам заложил проход. */
    static boolean ownWayOut(BoryaEntity who, BlockPos pos) {
        ClosedChunks own = OWN.get(who);
        return own != null && contains(own.current(), pos) && ownWall(who, pos);
    }

    private static boolean ownWall(BoryaEntity who, BlockPos pos) {
        OwnMine.Expedition trip = who.ownMine().trip();
        return trip != null && trip.step2 == OwnMine.Step.UP
            && who.ownMine().ownWall(pos, who.level().getBlockState(pos));
    }

    /** Закрыто там, где он стоит, или рядом с ним: выйти отсюда копая он не может. */
    static boolean closedAround(BoryaEntity who) {
        BlockPos there = who.blockPosition();
        return closed(who, there) || Direction.Plane.HORIZONTAL.stream().anyMatch(side -> closed(who, there.relative(side)));
    }

    /** Клетка, где нельзя работать для giver (null - своё дело), каким бы делом Боря сейчас ни был занят. */
    static boolean closedTo(BoryaEntity who, UUID giver, BlockPos pos) {
        ClosedChunks own = OWN.get(who);
        if (own == null || !own.matters() || !(who.level() instanceof ServerLevel world)) {
            return false;
        }

        UUID person = person(who, giver);
        if (!own.knows(person)) {
            meet(world, who, own, person);
        }
        return contains(own.of(person), pos);
    }

    /**
     * Можно ли в его нынешнем деле брать из обычного хранилища тут: на закрытой земле - только в его собственном доме.
     * Хижины, стеллажи и склады колонии (mcfriend:not_storage) он не открывает нигде.
     */
    static boolean mayTake(BoryaEntity who, BlockPos chest) {
        ClosedChunks own = OWN.get(who);
        if (own == null || own.current().isEmpty() || inHisHome(who, chest)) {
            return true;
        }

        // Двойной сундук на границе: закрыта одна половина - закрыт весь.
        BlockPos half = Storage.otherHalf(chest, who.level().getBlockState(chest));
        return !contains(own.current(), chest) && (half == null || !contains(own.current(), half));
    }

    // Привал - его дом, только если его дал хозяин постоянного дома и земля тому открыта: иначе гость привалом открыл бы
    // сундуки колонии.
    private static boolean inHisHome(BoryaEntity who, BlockPos pos) {
        HomeMemory.Home primary = who.home().primaryHome();
        HomeMemory.Home temporary = who.home().temporaryHome();
        return primary != null && BoryaBed.inHome(primary, pos)
            || ColonyPerson.ownCamp(primary, temporary) && BoryaBed.inHome(temporary, pos) && !closedTo(who, null, pos);
    }

    private static boolean contains(LongSet closed, BlockPos pos) {
        return !closed.isEmpty() && closed.contains(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
    }

    /** Блок, который Боря не ломает: из mcfriend:never_break, плодового дерева (Trees.fruitTree), в закрытой колонии. */
    public static boolean untouchable(BlockGetter level, BlockPos pos, BlockState state) {
        return state.is(NEVER_BREAK) || Trees.fruitTree(state) || closed(level, pos);
    }

    /** То же для этого Бори в его нынешнем деле. */
    public static boolean untouchable(BoryaEntity who, BlockPos pos, BlockState state) {
        return state.is(NEVER_BREAK) || Trees.fruitTree(state) || closed(who, pos);
    }

    /** Дальше землю судить с правами того, для кого это дело; null - без дела, своё. */
    static void judgeFor(BoryaEntity who, Task task) {
        // Без колонии рядом чьи права, всё равно: не искать, для кого дело (это спрашивают по два раза на дело в тик).
        ClosedChunks own = OWN.get(who);
        if (own == null || !own.matters()) {
            return;
        }

        judge(who, giver(who, task));
    }

    /** Игрок послал его куда-то сам, без дела: землю судим для этого игрока ещё до поиска пути. */
    public static void judgeForOrder(BoryaEntity who, Player owner) {
        judge(who, owner.getUUID());
    }

    private static void judge(BoryaEntity who, UUID giver) {
        ClosedChunks own = OWN.get(who);
        if (own == null || !own.matters() || !(who.level() instanceof ServerLevel world)) {
            return;
        }

        UUID person = person(who, giver);
        LongSet was = own.current();
        boolean met = !own.knows(person);
        if (met) {
            meet(world, who, own, person);
        }
        own.turnTo(person);
        if (met || own.current() != was) {
            publish(world, who, own);
        }
    }

    /** Берётся ли он за это дело: и место, и цели, которые дело выбирает в claims, - с правами его человека. */
    static boolean claims(BoryaEntity who, Task task) {
        judgeFor(who, task);
        try {
            return allows(who, task) && task.claims(who);
        } finally {
            judgeFor(who, who.tasks().current());
        }
    }

    /** Дело, которое меняет блоки или трогает хозяйство вокруг: в закрытой колонии Боря за него не берётся. */
    static boolean allows(BoryaEntity who, Task task) {
        boolean mining = task instanceof HimselfIntoMine || task instanceof MinePrep;
        return allows(who, task, closed(who, mining ? mineAt(who) : who.blockPosition()));
    }

    private static boolean allows(BoryaEntity who, Task task, boolean shut) {
        return !shut || !work(task) || onlyEnds(who, task) || supply(who, task);
    }

    /** Осталось кончить начатое: слезть, подняться, отдать или отнести в сундук. Блоков колонии это не трогает. */
    private static boolean onlyEnds(BoryaEntity who, Task task) {
        return task instanceof Wood && (Wood.onlyEnds(who) || Wood.mustClimbDown(who))
            || task instanceof HimselfIntoMine && HimselfIntoMine.onlyEnds(who);
    }

    /**
     * Дрова или камень ради заказа на вещь. Его дом может стоять на земле, закрытой давшему заказ, а нужное расти
     * снаружи: за такое дело он берётся и отсюда. Деревья, блоки, путь и столб на закрытой земле отсеяны и так.
     * Заказ игрока на дрова и блоки - тоже: он сам кончится, если вокруг всё закрыто, и не держит очередь.
     */
    private static boolean supply(BoryaEntity who, Task task) {
        Request wood = who.firewood();
        return task instanceof Wood && wood != null && (wood.forOrder || !wood.oneself && !wood.help)
            || task instanceof MineOrderTask && who.mineOrder().active();
    }

    /** Поход в свою шахту судят по ней самой: идти к ней можно и через закрытое. Шахты нет - по месту, где он стоит. */
    private static BlockPos mineAt(BoryaEntity who) {
        return who.ownMine().exists() ? who.ownMine().entrance() : who.blockPosition();
    }

    /** Копать свою шахту (или новую тут) giver не может: в поход за него не идёт. */
    public static boolean mineClosedTo(BoryaEntity who, UUID giver) {
        return closedTo(who, giver, mineAt(who));
    }

    /** Рядом есть земля, закрытая giver: не нашёл он там нужное, может быть, только поэтому. */
    static boolean closedNear(BoryaEntity who, UUID giver) {
        if (closedTo(who, giver, who.blockPosition())) {
            return true;
        }

        ClosedChunks own = OWN.get(who);
        return own != null && !ClosedChunks.around(own.of(person(who, giver)), who.blockPosition().getX() >> 4,
            who.blockPosition().getZ() >> 4, RADIUS).isEmpty();
    }

    /**
     * Стоит на закрытой земле, а дело вне её: идёт через неё к месту снаружи или достал до наружного блока с этой
     * стороны границы. Тогда дело не бросает; ломать и ставить на самой закрытой земле ему и так нельзя.
     */
    static boolean worksOutside(BoryaEntity who, Task task) {
        BlockPos goal = who.goalsMove();
        BlockPos work = task.workAt();
        return goal != null && !closed(who, goal) || work != null && !closed(who, work);
    }

    /** Незаконченный заказ игрока: вещь, блоки или дрова. */
    static boolean hasOrder(BoryaEntity who) {
        Request wood = who.firewood();
        return who.craftOrder().active() || who.mineOrder().active()
            || wood != null && !wood.oneself && !wood.help && !Wood.onlyEnds(who);
    }

    /** Кто дал незаконченный заказ (null - заказа нет): заказ от другого - новый повод объяснить, почему не работает. */
    static UUID orderGiver(BoryaEntity who) {
        if (!hasOrder(who)) {
            return null;
        }

        UUID giver = who.craftOrder().active() ? who.craftOrder().askedBy()
            : who.mineOrder().active() ? who.mineOrder().asker() : who.firewood().whose;
        return giver == null ? who.getUUID() : giver;
    }

    /** Заказ стоит, потому что там, где Боря сейчас, давшему его работать нельзя. */
    static boolean orderClosed(BoryaEntity who) {
        ClosedChunks own = OWN.get(who);
        if (own == null || !own.matters()) {
            return false;
        }

        Task task = orderTask(who);
        return task != null && !allows(who, task, closedTo(who, task.doneFor(who), who.blockPosition()));
    }

    private static Task orderTask(BoryaEntity who) {
        Request wood = who.firewood();
        if (who.mineOrder().active()) {
            return who.tasks().find(MineOrderTask.class);
        } else if (wood != null && (wood.forOrder || !wood.oneself && !wood.help) && !Wood.onlyEnds(who)) {
            return who.tasks().find(Wood.class);
        } else {
            return who.craftOrder().active() ? who.tasks().find(CraftOrderTask.class) : null;
        }
    }

    private static boolean work(Task task) {
        return task instanceof Wood
            || task instanceof Mines
            || task instanceof MineOrderTask
            || task instanceof HimselfIntoMine
            || task instanceof MinePrep
            || task instanceof LearnsToDig
            || task instanceof PitFill
            || task instanceof Dismantle
            || task instanceof PlantsGrove
            || task instanceof ForSaplings
            || task instanceof Farming
            || task instanceof Husbandry
            || task instanceof Berries
            || task instanceof DigsStone
            || task instanceof Blocks
            || task instanceof HomeRepair
            || task instanceof HomeBuilding
            || task instanceof MakesThings
            || task instanceof CraftOrderTask
            || task instanceof Cooking
            || task instanceof BedCarry;
    }

    private static UUID person(BoryaEntity who, Task task) {
        return person(who, giver(who, task));
    }

    /** Без дела он идёт, куда послал игрок (WalkerEntity.orderedBy), или стоит сам по себе. */
    private static UUID giver(BoryaEntity who, Task task) {
        return task != null ? task.doneFor(who) : who.ordered() ? who.orderedBy() : null;
    }

    private static UUID person(BoryaEntity who, UUID giver) {
        if (!api.byUuid()) {
            return ColonyPerson.UNKNOWN;
        }

        Player caller = who.caller();
        UUID homeOwner = ColonyPerson.homeOwner(who.home().primaryHome(), who.home().temporaryHome());
        return ColonyPerson.of(giver, who.getUUID(),
            ColonyPerson.ownWork(homeOwner, caller == null ? null : caller.getUUID()));
    }

    /** Все, для кого у него сейчас могут быть дела: обычно один-три человека. */
    private static Set<UUID> persons(BoryaEntity who) {
        Set<UUID> persons = new HashSet<>();
        persons.add(person(who, (Task) null));
        persons.add(person(who, (UUID) null));
        for (Task task : who.tasks().all()) {
            persons.add(person(who, task));
        }
        return persons;
    }

    /** Новый человек: землю для него судим сразу, старый ответ о другом ему не годится. */
    private static void meet(ServerLevel world, BoryaEntity who, ClosedChunks own, UUID person) {
        Set<UUID> persons = persons(who);
        persons.add(person);
        refresh(world, who, own, persons);
    }

    private static void refresh(ServerLevel world, BoryaEntity borya, ClosedChunks own, Set<UUID> persons) {
        Map<UUID, LongSet> shut = new HashMap<>();
        persons.forEach(person -> shut.put(person, new LongOpenHashSet()));
        LongOpenHashSet seen = new LongOpenHashSet();
        LongOpenHashSet inColony = new LongOpenHashSet();
        // Колония -> наборы тех, кому она закрыта: о правах каждого спрашиваем колонию один раз за опрос.
        Map<Object, List<LongSet>> closedTo = new IdentityHashMap<>();
        int centreX = borya.blockPosition().getX() >> 4;
        int centreZ = borya.blockPosition().getZ() >> 4;
        own.askedAround(centreX, centreZ);
        try {
            for (int chunkX = centreX - RADIUS; chunkX <= centreX + RADIUS; chunkX++) {
                for (int chunkZ = centreZ - RADIUS; chunkZ <= centreZ + RADIUS; chunkZ++) {
                    // Незагруженный кусок не трогаем и не грузим: там Боря и не работает.
                    if (!world.hasChunk(chunkX, chunkZ)) {
                        continue;
                    }

                    long key = ChunkPos.asLong(chunkX, chunkZ);
                    seen.add(key);
                    Object colony = api.colonyAt(world, new BlockPos(chunkX << 4, 64, chunkZ << 4));
                    if (colony == null) {
                        continue;
                    }

                    inColony.add(key);
                    List<LongSet> sets = closedTo.get(colony);
                    if (sets == null) {
                        sets = new ArrayList<>();
                        for (UUID person : persons) {
                            if (!api.permits(colony, person, online(world, borya, person))) {
                                sets.add(shut.get(person));
                            }
                        }
                        closedTo.put(colony, sets);
                    }
                    sets.forEach(set -> set.add(key));
                }
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            // Обойдённую часть кусков не берём: остаются прежние наборы целиком.
            if (world.getGameTime() >= nextWarning) {
                nextWarning = world.getGameTime() + WARN_EVERY;
                McFriend.LOGGER.warn("MineColonies colony API failed, borders keep their last known state", error);
            }
            own.notJudged(persons);
            return;
        }

        own.judged(inColony, seen, shut);
    }

    /** Действующий набор мира: его, вместе с тем, что закрыто другим Борям этого мира в их нынешних делах. */
    private static void publish(ServerLevel world, BoryaEntity borya, ClosedChunks own) {
        List<LongSet> others = new ArrayList<>();
        OWN.forEach((other, chunks) -> {
            if (other != borya && other.level() == world && !other.isRemoved() && !chunks.current().isEmpty()) {
                others.add(chunks.current());
            }
        });
        CLOSED.put(world.dimension(), own.with(others));
    }

    /** Ближайшего игрока берём, только если API по UUID не спросить: иначе неясно чьё дело открыл бы любой рядом. */
    private static Player online(ServerLevel world, BoryaEntity borya, UUID person) {
        if (person == null) {
            return api.byUuid() ? null : player(borya);
        }
        return world.getServer().getPlayerList().getPlayer(person);
    }

    /** Чьи права, если API не знает рангов по UUID: ближайший живой настоящий игрок не дальше PLAYER_RANGE. */
    private static Player player(BoryaEntity borya) {
        return borya.level().getNearestPlayer(borya.getX(), borya.getY(), borya.getZ(), PLAYER_RANGE,
            candidate -> candidate instanceof Player one && one.isAlive() && !one.isSpectator() && !FakePlayers.fake(one));
    }

    private static ColonyRights api() {
        if (!lookedUp) {
            lookedUp = true;
            try {
                api = ColonyRights.find();
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                McFriend.LOGGER.warn("MineColonies colony API unavailable, colony borders are not respected", error);
            }
        }
        return api;
    }
}
