package net.donila.friend.skills;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.donila.friend.McFriend;
import net.donila.friend.platform.ClientOnly;
import net.donila.friend.platform.Network;
import net.donila.friend.platform.Platform;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Навыки мира на выделенном сервере.
 *
 * <p>Навыки живут в {@link WorldSkills} сервера, а окна навыков читают {@link WorldSkills} своего процесса.
 * В одиночной игре это один объект. Клиенту выделенного сервера сервер шлёт снимок целиком: при входе,
 * раз в секунду, если что-то поменялось, и сразу после каждого запроса.
 *
 * <p>Обратно клиент снимок не шлёт. Окно, как и раньше, меняет свою копию (чтобы анимации шли сразу), а
 * серверу отправляет именованный запрос: купить узел, ступень показана, стенки и узлы показаны, отметка.
 * Сервер проверяет его своими правилами ({@link SkillRules}) и отвечает снимком, который заменяет копию.
 * Пока на запросы нет ответа, снимки старее них клиент не применяет, иначе окно на миг откатывалось бы.
 */
public final class SkillSync {
    private static final int MAX_NAME = 32;
    private static final int MAX_WALLS = 8;
    private static final int MAX_NODES = 32;

    public static final int FIGHT_LOCK_BROKE = 0;
    public static final int FIGHT_LOCK_CLOSED = 1;
    public static final int MINE_PICKAXE_SHOWN = 2;
    public static final int MINE_WINDOW_OPENED = 3;
    public static final int MINE_BACK_IN_GAME = 4;

    private static int ticks;
    private static CompoundTag sent;
    /** Сервер: сколько запросов каждого игрока уже обработано. */
    private static final Map<UUID, Integer> handled = new HashMap<>();
    /** Клиент: на какие запросы сервер ещё не ответил. */
    private static final SkillReplies<Snapshot> replies = new SkillReplies<>();

    private SkillSync() {
    }

    public static void register() {
        var network = Platform.get().network();
        network.s2c(Snapshot.TYPE, Snapshot.CODEC);
        network.c2s(Buy.TYPE, Buy.CODEC);
        network.c2s(ShowTier.TYPE, ShowTier.CODEC);
        network.c2s(ShowTree.TYPE, ShowTree.CODEC);
        network.c2s(Notice.TYPE, Notice.CODEC);
        network.onServer(Buy.TYPE, (buy, context) ->
            answer(context, () -> context.player().isAlive() && !context.player().isSpectator() && SkillRules.buy(buy.branch, buy.node)));
        network.onServer(ShowTier.TYPE, (show, context) -> answer(context, () -> SkillRules.showTier(show.branch, show.tier)));
        network.onServer(ShowTree.TYPE, (show, context) -> answer(context, () -> SkillRules.showTree(show.branch, show.walls, show.nodes)));
        network.onServer(Notice.TYPE, (notice, context) -> answer(context, () -> applyNotice(notice.kind)));
        Platform.get().events().playerJoin((player, server) -> send(player, snapshot(server)));
        Platform.get().events().playerDisconnect((player, server) -> handled.remove(player.getUUID()));
        Platform.get().events().serverTickEnd(server -> {
            if (++ticks % 20 == 0) {
                broadcast(server, false);
            }
        });
        Platform.get().events().serverStopped(server -> {
            sent = null;
            handled.clear();
        });
    }

    @ClientOnly
    public static void registerClient() {
        Platform.get().network().onClient(Snapshot.TYPE, (snapshot, context) -> context.execute(() -> {
            if (context.client().getConnection() != null) {
                accepted(snapshot, context.client().getConnection().registryAccess());
            }
        }));
        // За прокси сервер меняется без выхода. Вход обрабатывается до первого снимка: сервер шлёт снимок после него.
        Platform.get().client().playJoin((handler, minecraft) -> replies.reset());
        Platform.get().client().playDisconnect((handler, minecraft) -> forget());
        Platform.get().client().tickEnd(SkillSync::showOverdue);
    }

    /** Клиент: ответ на запрос потерялся, а новых снимков может и не быть - показать последний отложенный. */
    @ClientOnly
    private static void showOverdue(Minecraft minecraft) {
        if (minecraft.getConnection() == null) {
            return;
        }

        Snapshot overdue = replies.takeOverdue(Util.getMillis());
        if (overdue != null && WorldSkills.remoteClient()) {
            show(overdue, minecraft.getConnection().registryAccess());
        }
    }

    private static boolean applyNotice(int kind) {
        return switch (kind) {
            case FIGHT_LOCK_BROKE -> OpenSkills.fight() && FightProgress.lockBroke(true);
            case FIGHT_LOCK_CLOSED -> !OpenSkills.fight() && FightProgress.lockBroke(false);
            case MINE_PICKAXE_SHOWN -> MineProgress.take(MineProgress.PICKAXE) && MineProgress.showPickaxe();
            case MINE_WINDOW_OPENED -> {
                MineProgress.windowMineOpens();
                yield false;
            }
            case MINE_BACK_IN_GAME -> MineProgress.inGame();
            default -> false;
        };
    }

    /** Сервер: выполнить запрос и в любом случае ответить снимком, чтобы клиент не ждал зря. */
    private static void answer(Network.Context context, BooleanSupplier request) {
        context.execute(() -> {
            ServerPlayer player = context.player();
            MinecraftServer server = context.server();
            if (player == null || server == null) {
                return;
            }

            boolean changed = false;
            try {
                changed = request.getAsBoolean();
            } finally {
                handled.merge(player.getUUID(), 1, Integer::sum);
                if (changed) {
                    broadcast(server, true);
                } else {
                    send(player, snapshot(server));
                }
            }
        });
    }

    private static CompoundTag snapshot(MinecraftServer server) {
        return WorldSkills.get().save(new CompoundTag(), server.registryAccess());
    }

    private static void send(ServerPlayer player, CompoundTag data) {
        if (Platform.get().canSend(player, Snapshot.TYPE)) {
            Platform.get().sendToPlayer(player, new Snapshot(handled.getOrDefault(player.getUUID(), 0), data));
        }
    }

    private static void broadcast(MinecraftServer server, boolean always) {
        CompoundTag data = snapshot(server);
        if (!always && data.equals(sent)) {
            return;
        }

        sent = data;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            send(player, data);
        }
    }

    /** Сервер перед окном шахты: окно должно открыться уже с новыми навыками, а не со снимком секундной давности. */
    public static void sendNow(ServerPlayer player) {
        send(player, snapshot(player.server));
    }

    /** Клиент: снимок с сервера. В одиночной игре окно и так видит навыки сервера. */
    @ClientOnly
    private static void accepted(Snapshot snapshot, HolderLookup.Provider registries) {
        if (!WorldSkills.remoteClient()) {
            return;
        }

        if (replies.accept(snapshot, snapshot.answered, Util.getMillis())) {
            show(snapshot, registries);
        }
    }

    @ClientOnly
    private static void show(Snapshot snapshot, HolderLookup.Provider registries) {
        WorldSkills old = WorldSkills.get();
        WorldSkills skills = WorldSkills.load(snapshot.data, registries);
        // Часы первого копания клиент ведёт сам, в сохранение и в снимок они не попадают.
        skills.windowMineOpensMs = old.windowMineOpensMs;
        skills.returnWiggle = old.returnWiggle;
        skills.firstDigWaitSms = old.firstDigWaitSms;
        WorldSkills.substitute(skills);
    }

    @ClientOnly
    private static void forget() {
        if (WorldSkills.remoteClient()) {
            WorldSkills.resetClient();
        }

        replies.reset();
    }

    /** Клиент: окно купило узел в своей копии, теперь покупку проверяет и делает сервер. */
    @ClientOnly
    public static void buy(String branch, String node) {
        request(new Buy(branch, node));
    }

    @ClientOnly
    public static void showTier(String branch, int tier) {
        request(new ShowTier(branch, tier));
    }

    @ClientOnly
    public static void showTree(String branch, List<Integer> walls, List<String> nodes) {
        if (walls != null && nodes != null) {
            request(new ShowTree(branch, List.copyOf(walls), List.copyOf(nodes)));
        }
    }

    @ClientOnly
    public static void notice(int kind) {
        request(new Notice(kind));
    }

    @ClientOnly
    private static void request(CustomPacketPayload payload) {
        if (WorldSkills.remoteClient() && Platform.get().canSendToServer(payload.type())) {
            // Сначала отправка: на сорвавшийся запрос ответа не будет, ждать его нельзя.
            Platform.get().sendToServer(payload);
            replies.requestSent(Util.getMillis());
        }
    }

    private static int readCount(FriendlyByteBuf buf, int max) {
        int count = buf.readVarInt();
        if (count < 0 || count > max) {
            throw new DecoderException("mcfriend: list of " + count + " entries, at most " + max + " allowed");
        }

        return count;
    }

    /**
     * Сервер → клиент: навыки мира в том же виде, что в mcfriend_skills, и сколько запросов игрока учтено.
     * Id с _v2: прежний skills_snapshot нёс только NBT, а Fabric версию протокола канала не сверяет.
     */
    private record Snapshot(int answered, CompoundTag data) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(McFriend.id("skills_snapshot_v2"));
        static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Snapshot::answered, ByteBufCodecs.COMPOUND_TAG, Snapshot::data, Snapshot::new);

        @Override
        public Type<Snapshot> type() {
            return TYPE;
        }
    }

    /** Клиент → сервер: купить узел ветки. */
    private record Buy(String branch, String node) implements CustomPacketPayload {
        static final Type<Buy> TYPE = new Type<>(McFriend.id("skill_buy"));
        static final StreamCodec<RegistryFriendlyByteBuf, Buy> CODEC = StreamCodec.of(
            (buf, buy) -> {
                buf.writeUtf(buy.branch, MAX_NAME);
                buf.writeUtf(buy.node, MAX_NAME);
            },
            buf -> new Buy(buf.readUtf(MAX_NAME), buf.readUtf(MAX_NAME)));

        @Override
        public Type<Buy> type() {
            return TYPE;
        }
    }

    /** Клиент → сервер: окно доиграло повышение ступени ветки. */
    private record ShowTier(String branch, int tier) implements CustomPacketPayload {
        static final Type<ShowTier> TYPE = new Type<>(McFriend.id("skill_show_tier"));
        static final StreamCodec<RegistryFriendlyByteBuf, ShowTier> CODEC = StreamCodec.of(
            (buf, show) -> {
                buf.writeUtf(show.branch, MAX_NAME);
                buf.writeVarInt(show.tier);
            },
            buf -> new ShowTier(buf.readUtf(MAX_NAME), buf.readVarInt()));

        @Override
        public Type<ShowTier> type() {
            return TYPE;
        }
    }

    /** Клиент → сервер: окно боя или шахты показало эти стенки и узлы. */
    private record ShowTree(String branch, List<Integer> walls, List<String> nodes) implements CustomPacketPayload {
        static final Type<ShowTree> TYPE = new Type<>(McFriend.id("skill_show_tree"));
        static final StreamCodec<RegistryFriendlyByteBuf, ShowTree> CODEC = StreamCodec.of(ShowTree::write, ShowTree::read);

        private static ShowTree read(RegistryFriendlyByteBuf buf) {
            String branch = buf.readUtf(MAX_NAME);
            int wallCount = readCount(buf, MAX_WALLS);
            List<Integer> walls = new ArrayList<>(wallCount);
            for (int i = 0; i < wallCount; i++) {
                walls.add(buf.readVarInt());
            }

            int nodeCount = readCount(buf, MAX_NODES);
            List<String> nodes = new ArrayList<>(nodeCount);
            for (int i = 0; i < nodeCount; i++) {
                nodes.add(buf.readUtf(MAX_NAME));
            }

            return new ShowTree(branch, walls, nodes);
        }

        private static void write(RegistryFriendlyByteBuf buf, ShowTree show) {
            buf.writeUtf(show.branch, MAX_NAME);
            buf.writeVarInt(show.walls.size());
            show.walls.forEach(buf::writeVarInt);
            buf.writeVarInt(show.nodes.size());
            show.nodes.forEach(node -> buf.writeUtf(node, MAX_NAME));
        }

        @Override
        public Type<ShowTree> type() {
            return TYPE;
        }
    }

    /** Клиент → сервер: отметка окна (замок боя, кирка шахты, окно шахты открыто, игрок вернулся в игру). */
    private record Notice(int kind) implements CustomPacketPayload {
        static final Type<Notice> TYPE = new Type<>(McFriend.id("skill_notice"));
        static final StreamCodec<RegistryFriendlyByteBuf, Notice> CODEC = StreamCodec.of(
            (buf, notice) -> buf.writeByte(notice.kind), buf -> new Notice(buf.readUnsignedByte()));

        @Override
        public Type<Notice> type() {
            return TYPE;
        }
    }
}
