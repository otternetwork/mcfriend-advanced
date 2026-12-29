package net.donila.friend.task;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.FakePlayers;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.move.Snapshot;
import net.donila.friend.wood.Request;
import net.donila.friend.wood.Trees;
import net.minecraft.core.BlockPos;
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

// Земля колоний MineColonies (Forge 1.20.1, NeoForge 1.21.1). Внутри колонии Боря своей работы не делает: не рубит,
// не копает, не ставит и не ломает блоки, если правила колонии (IPermissions) не дают этого игроку рядом с ним -
// ломать (BREAK_BLOCKS) и ставить (PLACE_BLOCKS) сразу. Нет игрока рядом - земля колонии закрыта.
// Колонию по куску спрашиваем через IColonyManager на потоке сервера раз в REFRESH тиков для кусков вокруг Бори и
// пишем закрытые куски в неизменяемый набор на мир: путь ищется в другом потоке (Snapshot), он читает только набор.
// Борь может быть несколько, и рядом с каждым свой игрок со своими правами: у каждого свой набор (OWN), а набор на
// мир закрывает кусок, пока он закрыт хоть одному Боре поблизости - кто спрашивает, по миру или снимку не узнать.
// Закрытый кусок для Бори - неломаемый (Breaking.ticks), туда он не кладёт мост (Moves), рабочие дела там не берёт
// (allows), деревья в нём не выбирает (Wood), а Level.destroyBlock от его имени там отменяется (mixin/ColonyBreakGuard).
// Данных колонии не меняем: только чтение. Всё через отражение; если API не нашлось - одна строка в лог, и колонии
// не учитываются. Нашлось, но на вопрос ответило ошибкой - закрытое остаётся закрытым, как было известно, строка
// в лог не чаще раза в WARN_EVERY, и через REFRESH тиков спрашиваем снова.
// Жители, гости и наёмники - свои (тег mcfriend:friendly, OwnedMobs.truce), хижины, стеллажи и
// склады - не его хранилище (mcfriend:not_storage). Хижины, ленты стройки, путевые точки, ворота, флаги и прочие
// блоки колонии из тега mcfriend:never_break Боря не ломает нигде, даже если ему можно (Breaking.ticks, ColonyBreakGuard).
public final class Colonies implements FriendModule {
    public static final String ID = "minecolonies";
    private static final String API = "com.minecolonies.api.colony.";
    /** Блоки, которые Боря не ломает никогда и нигде. Датапак может дополнить. */
    private static final TagKey<Block> NEVER_BREAK = TagKey.create(Registries.BLOCK, McFriend.id("never_break"));
    private static final int REFRESH = 40;
    private static final int RADIUS = 6;
    private static final double PLAYER_RANGE = 32.0;
    private static final Map<ResourceKey<Level>, LongSet> CLOSED = new ConcurrentHashMap<>();
    /** Что закрыто каждому Боре вокруг него самого, по его последнему опросу. Только поток сервера. */
    private static final Map<BoryaEntity, LongSet> OWN = new WeakHashMap<>();
    private static Api api;
    private static boolean lookedUp;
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
    }

    @Override
    public void tick(BoryaEntity borya) {
        if (borya.level() instanceof ServerLevel world) {
            // До первого удачного опроса ему закрыто то, что вокруг уже закрыто: иначе его открыл бы опрос другого.
            OWN.computeIfAbsent(borya, fresh -> ClosedChunks.around(closedChunks(world),
                fresh.blockPosition().getX() >> 4, fresh.blockPosition().getZ() >> 4, RADIUS));
            if (IntegrationWorld.interval(borya, REFRESH)) {
                refresh(world, borya);
            }
        }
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

    /** Блок, который Боря не ломает: из mcfriend:never_break, плодового дерева (Trees.fruitTree), в закрытой колонии. */
    public static boolean untouchable(BlockGetter level, BlockPos pos, BlockState state) {
        return state.is(NEVER_BREAK) || Trees.fruitTree(state) || closed(level, pos);
    }

    /** Дело, которое меняет блоки или трогает хозяйство вокруг: в закрытой колонии Боря за него не берётся. */
    static boolean allows(BoryaEntity who, Task task) {
        return !work(task) || !closed(who.level(), who.blockPosition()) || task instanceof Wood && Wood.onlyEnds(who);
    }

    /**
     * Стоит на закрытой земле, а дело вне её: идёт через неё к месту снаружи или достал до наружного блока с этой
     * стороны границы. Тогда дело не бросает; ломать и ставить на самой закрытой земле ему и так нельзя.
     */
    static boolean worksOutside(BoryaEntity who, Task task) {
        BlockPos goal = who.goalsMove();
        BlockPos work = task.workAt();
        return goal != null && !closed(who.level(), goal) || work != null && !closed(who.level(), work);
    }

    /** Незаконченный заказ игрока: вещь, блоки или дрова. */
    static boolean hasOrder(BoryaEntity who) {
        Request wood = who.firewood();
        return who.craftOrder().active() || who.mineOrder().active()
            || wood != null && !wood.oneself && !wood.help && !Wood.onlyEnds(who);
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

    private static void refresh(ServerLevel world, BoryaEntity borya) {
        Api found = api();
        if (found == null) {
            return;
        }

        LongSet was = closedChunks(world);
        LongOpenHashSet closed = new LongOpenHashSet(was);
        LongSet ownBefore = OWN.getOrDefault(borya, LongSets.EMPTY_SET);
        LongOpenHashSet own = new LongOpenHashSet();
        List<LongSet> others = othersClosed(world, borya);
        Player player = player(borya);
        Map<Object, Boolean> verdicts = new IdentityHashMap<>();
        int centreX = borya.blockPosition().getX() >> 4;
        int centreZ = borya.blockPosition().getZ() >> 4;
        try {
            for (int chunkX = centreX - RADIUS; chunkX <= centreX + RADIUS; chunkX++) {
                for (int chunkZ = centreZ - RADIUS; chunkZ <= centreZ + RADIUS; chunkZ++) {
                    long key = ChunkPos.asLong(chunkX, chunkZ);
                    // Незагруженный кусок не трогаем и не грузим: там Боря и не работает.
                    if (!world.hasChunk(chunkX, chunkZ)) {
                        if (ownBefore.contains(key)) {
                            own.add(key);
                        }
                        continue;
                    }

                    Object colony = found.colonyAt.invoke(found.manager(), world, new BlockPos(chunkX << 4, 64, chunkZ << 4));
                    boolean shut = colony != null && !verdicts.computeIfAbsent(colony, any -> found.permits(any, player));
                    ClosedChunks.judge(key, shut, own, closed, others);
                }
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            // Обойдённую часть кусков не публикуем: в CLOSED остаётся прежний набор целиком.
            if (world.getGameTime() >= nextWarning) {
                nextWarning = world.getGameTime() + WARN_EVERY;
                McFriend.LOGGER.warn("MineColonies colony API failed, borders keep their last known state", error);
            }
            return;
        }

        OWN.put(borya, own);
        if (!closed.equals(was)) {
            CLOSED.put(world.dimension(), closed.isEmpty() ? LongSets.EMPTY_SET : LongSets.unmodifiable(closed));
        }
    }

    /** Наборы других Борь этого мира; убранных и выгруженных забывает. */
    private static List<LongSet> othersClosed(ServerLevel world, BoryaEntity borya) {
        OWN.keySet().removeIf(BoryaEntity::isRemoved);
        List<LongSet> others = new ArrayList<>();
        OWN.forEach((other, closed) -> {
            if (other != borya && other.level() == world) {
                others.add(closed);
            }
        });
        return others;
    }

    /** Игрок, с которым Боря сейчас: ближайший живой настоящий игрок не дальше PLAYER_RANGE. */
    private static Player player(BoryaEntity borya) {
        return borya.level().getNearestPlayer(borya.getX(), borya.getY(), borya.getZ(), PLAYER_RANGE,
            candidate -> candidate instanceof Player one && one.isAlive() && !one.isSpectator() && !FakePlayers.fake(one));
    }

    private static Api api() {
        if (!lookedUp) {
            lookedUp = true;
            try {
                api = new Api();
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                McFriend.LOGGER.warn("MineColonies colony API unavailable, colony borders are not respected", error);
            }
        }
        return api;
    }

    // IColonyManager.getInstance().getColonyByPosFromWorld(Level, BlockPos) -> IColony или null;
    // IColony.getPermissions().hasPermission(Player, Action) - только чтение рангов, данные колонии не меняются.
    private static final class Api {
        final Method instance;
        final Method colonyAt;
        final Method permissions;
        final Method hasPermission;
        final Object breakBlocks;
        final Object placeBlocks;

        Api() throws ReflectiveOperationException {
            Class<?> manager = Class.forName(API + "IColonyManager");
            Class<?> colony = Class.forName(API + "IColony");
            Class<?> rules = Class.forName(API + "permissions.IPermissions");
            Class<?> action = Class.forName(API + "permissions.Action");
            instance = manager.getMethod("getInstance");
            colonyAt = manager.getMethod("getColonyByPosFromWorld", Level.class, BlockPos.class);
            permissions = colony.getMethod("getPermissions");
            hasPermission = rules.getMethod("hasPermission", Player.class, action);
            breakBlocks = action.getField("BREAK_BLOCKS").get(null);
            placeBlocks = action.getField("PLACE_BLOCKS").get(null);
        }

        Object manager() throws ReflectiveOperationException {
            return instance.invoke(null);
        }

        boolean permits(Object colony, Player player) {
            if (player == null) {
                return false;
            }
            try {
                Object rules = permissions.invoke(colony);
                return rules != null
                    && Boolean.TRUE.equals(hasPermission.invoke(rules, player, breakBlocks))
                    && Boolean.TRUE.equals(hasPermission.invoke(rules, player, placeBlocks));
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(error);
            }
        }
    }
}
