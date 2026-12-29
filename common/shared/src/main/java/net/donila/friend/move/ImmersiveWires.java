package net.donila.friend.move;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

// Голые провода Immersive Engineering (медь, электрум, сталь - IShockingWire) бьют током того, кто их задел. Боря
// обходит клетки, через которые они идут, как огонь. Изолированные провода не бьют - их не трогает.
// Клетки провода мод держит сам (WireCollisionData, только на сервере); API отдаёт их по одной клетке, а путь Бори
// ищется в другом потоке по Snapshot, поэтому раз в REFRESH тиков на потоке сервера список клеток с голыми проводами
// мира переписывается в неизменяемый набор, и поиск пути читает только его. Всё через отражение: без мода сборка и
// игра те же; если API мода не нашлось или сломалось - одна строка в лог, и провода больше не учитываются.
// Выключатель immersiveengineering.wires=false.
public final class ImmersiveWires {
    public static final String ID = "immersiveengineering.wires";
    private static final String MOD = "immersiveengineering";
    private static final String API = "blusunrize.immersiveengineering.api.wires.";
    private static final int REFRESH = 100;
    private static final Map<ResourceKey<Level>, Cells> CELLS = new ConcurrentHashMap<>();
    private static Api api;
    private static boolean lookedUp;

    private ImmersiveWires() {
    }

    public static void register() {
        FriendModules.define(ID, "true");
    }

    /** Клетка, через которую идёт голый провод. level - мир сервера или снимок для поиска пути; иначе - нет. */
    public static boolean shocks(BlockGetter level, BlockPos pos) {
        LongSet wired = level instanceof Snapshot snapshot ? snapshot.shockingWires()
            : level instanceof ServerLevel server ? cells(server) : LongSets.EMPTY_SET;
        return !wired.isEmpty() && wired.contains(pos.asLong());
    }

    /** Клетки с голыми проводами этого мира. Пересчитывает только на потоке сервера, другим потокам - последнее. */
    static LongSet cells(Level level) {
        if (!(level instanceof ServerLevel server)) {
            return LongSets.EMPTY_SET;
        }

        Cells known = CELLS.get(server.dimension());
        if (!server.getServer().isSameThread()) {
            return known == null ? LongSets.EMPTY_SET : known.wired();
        }

        long now = server.getGameTime();
        boolean fresh = known != null && now >= known.taken() && now - known.taken() < REFRESH;
        if (fresh) {
            return known.wired();
        }

        LongSet wired = read(server);
        CELLS.put(server.dimension(), new Cells(now, wired));
        return wired;
    }

    private static LongSet read(ServerLevel level) {
        if (!FriendModules.option(ID, true) || !Platform.get().isModLoaded(MOD)) {
            return LongSets.EMPTY_SET;
        }

        if (!lookedUp) {
            lookedUp = true;
            try {
                api = new Api();
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                McFriend.LOGGER.warn("Immersive Engineering wire API unavailable, bare wires are not avoided", error);
            }
        }

        Api found = api;
        if (found == null) {
            return LongSets.EMPTY_SET;
        }

        try {
            Object network = found.network.invoke(null, level);
            Object collisions = found.collisionData.invoke(network);
            LongOpenHashSet wired = new LongOpenHashSet();
            for (Map.Entry<?, ?> cell : ((Map<?, ?>) found.blockToWires.get(collisions)).entrySet()) {
                if (cell.getKey() instanceof BlockPos pos && cell.getValue() instanceof Collection<?> wires
                    && shocking(found, wires)) {
                    wired.add(pos.asLong());
                }
            }
            return LongSets.unmodifiable(wired);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            api = null;
            McFriend.LOGGER.warn("Immersive Engineering wires could not be read, bare wires are not avoided", error);
            return LongSets.EMPTY_SET;
        }
    }

    private static boolean shocking(Api found, Collection<?> wires) throws ReflectiveOperationException {
        for (Object info : wires) {
            Object connection = found.connection.invoke(info);
            if (connection != null && found.shocking.isInstance(found.type.get(connection))) {
                return true;
            }
        }
        return false;
    }

    private record Cells(long taken, LongSet wired) {
    }

    // GlobalWireNetwork.getNetwork(Level).getCollisionData() -> поле blockToWires (клетка -> List<CollisionInfo>);
    // CollisionInfo.connection().type - вид провода, бьёт током тот, что WireDamageHandler.IShockingWire.
    private static final class Api {
        final Method network;
        final Method collisionData;
        final Field blockToWires;
        final Method connection;
        final Field type;
        final Class<?> shocking;

        Api() throws ReflectiveOperationException {
            Class<?> global = Class.forName(API + "GlobalWireNetwork");
            Class<?> collisions = Class.forName(API + "WireCollisionData");
            network = global.getMethod("getNetwork", Level.class);
            collisionData = global.getMethod("getCollisionData");
            blockToWires = collisions.getDeclaredField("blockToWires");
            blockToWires.setAccessible(true);
            connection = Class.forName(API + "WireCollisionData$CollisionInfo").getMethod("connection");
            type = Class.forName(API + "Connection").getField("type");
            shocking = Class.forName(API + "localhandlers.WireDamageHandler$IShockingWire");
            if (!Map.class.isAssignableFrom(blockToWires.getType())) {
                throw new NoSuchFieldException("blockToWires is not a map");
            }
        }
    }
}
