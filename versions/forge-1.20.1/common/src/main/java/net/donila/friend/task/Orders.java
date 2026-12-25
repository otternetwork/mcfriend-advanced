package net.donila.friend.task;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.meter.Tiredness;
import net.donila.friend.platform.Network;
import net.donila.friend.platform.Platform;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.PlayerLanguage;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Заказы для сервера: пункты колеса («Сделай вещь…», «Добудь блок…», «Отмени заказ»), окно заказа (что заказать,
 * что идёт, почему нельзя) и его сообщения. Заказ общий: смотреть и отменять может любой игрок рядом,
 * попросивший только получает сделанное. Сервер проверяет всё заново: Борю рядом, вещь, число, причины.
 * Очередь заказов ({@link OrderQueue}) - тоже общая: ставить, убирать и двигать пункты может любой игрок.
 */
public final class Orders {
    public static final String OPEN = "заказ_окно";
    public static final String OPEN_MINE = "заказ_окно_добыча";
    public static final String CANCEL = "заказ_отмена";
    static final double FAR = 32.0;
    static final long BETWEEN = 10L;
    static final int MINE_MOST = 64;
    private static final Map<UUID, Long> WATCHERS = new HashMap<>();
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();
    private static final Map<UUID, String> REFUSAL = new HashMap<>();
    // Окна, которые знают об очереди (новый клиент): только им шлётся OrderQueueState.
    private static final Set<UUID> QUEUE_WATCHERS = new HashSet<>();

    private Orders() {
    }

    public static void register() {
        Platform.get().network().c2s(new Network.Type<>(OrderAsk.class, OrderAsk.ID, OrderAsk::read));
        Platform.get().network().s2c(new Network.Type<>(OrderState.class, OrderState.ID, OrderState::read));
        Platform.get().network().onServer(OrderAsk.class, (ask, context) -> context.server().execute(() -> asked(context.player(), ask)));
        Platform.get().events().serverTickEnd(Orders::tick);
        Platform.get().events().playerDisconnect((player, server) -> {
            WATCHERS.remove(player.getUUID());
            LAST_ACTION.remove(player.getUUID());
            REFUSAL.remove(player.getUUID());
            QUEUE_WATCHERS.remove(player.getUUID());
        });
    }

    /** Сообщение очереди (order_queue) - объявляется последним, после chat_reply. */
    public static void registerQueue() {
        Platform.get().network().s2c(new Network.Type<>(OrderQueueState.class, OrderQueueState.ID, OrderQueueState::read));
    }

    /** Можно ли заказать добычу такого блока из окна: природный камень, земля, песок, гравий, глина и руда. */
    public static boolean mineable(Item item) {
        if (!(item instanceof BlockItem blockItem)) {
            return false;
        }

        BlockState state = blockItem.getBlock().defaultBlockState();
        boolean ore = state.is(BlockTags.COAL_ORES)
            || state.is(BlockTags.IRON_ORES)
            || state.is(BlockTags.COPPER_ORES)
            || state.is(BlockTags.GOLD_ORES)
            || state.is(BlockTags.REDSTONE_ORES)
            || state.is(BlockTags.LAPIS_ORES)
            || state.is(BlockTags.DIAMOND_ORES)
            || state.is(BlockTags.EMERALD_ORES);
        return MineOrder.unfit(state) == null && (ore || CraftSupply.mineBlock(item) != null);
    }

    // ---- колесо ----

    /** Пункты папки «Поручения…»: окно заказа (с ходом заказа, если он идёт), отмена и окно добычи. */
    public static void wheel(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer) {
        CraftOrder order = borya.craftOrder();
        if (order.active()) {
            String label = String.format(Locale.ROOT, PlayerLanguage.tr(player, "Заказ: %d из %d"), Math.min(order.made(), order.count()), order.count());
            answer.add(new WheelShow.Answer(OPEN, label, true, "", Wheel.ASKED));
            answer.add(new WheelShow.Answer(CANCEL, "Отмени заказ", true, "", Wheel.ASKED));
        } else {
            answer.add(new WheelShow.Answer(OPEN, "Сделай вещь…", true, "", Wheel.ASKED));
        }

        answer.add(new WheelShow.Answer(OPEN_MINE, "Добудь блок…", true, "", Wheel.ASKED));
    }

    public static boolean isChoice(String id) {
        return OPEN.equals(id) || OPEN_MINE.equals(id) || CANCEL.equals(id);
    }

    public static boolean choice(ServerPlayer player, BoryaEntity borya, String id) {
        if (CANCEL.equals(id)) {
            return cancel(player, borya);
        }

        WATCHERS.put(player.getUUID(), player.serverLevel().getGameTime());
        Platform.get().sendToPlayer(player, state(player, borya, true, OPEN_MINE.equals(id) ? 1 : 0));
        return true;
    }

    // ---- окно ----

    private static void asked(ServerPlayer player, OrderAsk ask) {
        if (player == null) {
            return;
        }

        BoryaEntity borya = Wheel.nearest2(player);
        long now2 = player.serverLevel().getGameTime();
        switch (ask.action()) {
            case OrderAsk.WATCH -> {
                WATCHERS.put(player.getUUID(), now2);
                if (OrderQueueState.ASKS.equals(ask.item())) {
                    QUEUE_WATCHERS.add(player.getUUID());
                }
            }
            case OrderAsk.CLOSE -> {
                WATCHERS.remove(player.getUUID());
                QUEUE_WATCHERS.remove(player.getUUID());
                return;
            }
            default -> {
                Long last = LAST_ACTION.get(player.getUUID());
                if (last != null && now2 - last < BETWEEN && now2 >= last) {
                    return;
                }

                LAST_ACTION.put(player.getUUID(), now2);
                if (borya == null) {
                    REFUSAL.put(player.getUUID(), "Бори рядом нет");
                } else if (ask.action() == OrderAsk.CRAFT) {
                    REFUSAL.put(player.getUUID(), startCraft(player, borya, ask.item(), ask.count()));
                } else if (ask.action() == OrderAsk.MINE) {
                    REFUSAL.put(player.getUUID(), startMine(player, borya, ask.item(), ask.count()));
                } else if (ask.action() == OrderAsk.CANCEL) {
                    cancel(player, borya);
                    REFUSAL.remove(player.getUUID());
                } else if (ask.action() == OrderAsk.QUEUE_CRAFT || ask.action() == OrderAsk.QUEUE_MINE) {
                    REFUSAL.put(player.getUUID(), enqueue(player, borya, ask.action() == OrderAsk.QUEUE_CRAFT, ask.item(), ask.count()));
                } else if (ask.action() == OrderAsk.QUEUE_REMOVE) {
                    dequeue(player, borya, ask.count());
                    REFUSAL.remove(player.getUUID());
                } else if (ask.action() == OrderAsk.QUEUE_EARLIER || ask.action() == OrderAsk.QUEUE_LATER) {
                    borya.orderQueue().move(ask.count(), ask.action() == OrderAsk.QUEUE_EARLIER ? -1 : 1);
                    REFUSAL.remove(player.getUUID());
                }
            }
        }

        if (borya != null) {
            send(player, borya);
        }
    }

    private static void send(ServerPlayer player, BoryaEntity borya) {
        Platform.get().sendToPlayer(player, state(player, borya, false, 0));
        if (QUEUE_WATCHERS.contains(player.getUUID())) {
            Platform.get().sendToPlayer(player, queueState(player, borya));
        }
    }

    static OrderQueueState queueState(ServerPlayer player, BoryaEntity borya) {
        List<OrderQueueState.Entry> items = new ArrayList<>();
        for (OrderQueue.Entry entry : borya.orderQueue().entries()) {
            items.add(new OrderQueueState.Entry(entry.number(), entry.kind(), entry.item(), entry.count(), entry.askedName()));
        }

        return new OrderQueueState(OrderQueue.MOST, items);
    }

    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0 || WATCHERS.isEmpty()) {
            return;
        }

        for (UUID watcher : Set.copyOf(WATCHERS.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(watcher);
            BoryaEntity borya = player == null ? null : Wheel.nearest2(player);
            if (borya == null) {
                WATCHERS.remove(watcher);
                QUEUE_WATCHERS.remove(watcher);
            } else {
                send(player, borya);
            }
        }
    }

    static OrderState state(ServerPlayer player, BoryaEntity borya, boolean open, int mode) {
        String why = craftCannot(player, borya);
        String mineWhy = mineCannot(player, borya);
        String refusal = REFUSAL.getOrDefault(player.getUUID(), "");
        CraftOrder order = borya.craftOrder();
        MineOrder mine = borya.mineOrder();
        if (order.active()) {
            String waitItem = order.waiting() && order.waitFor() != Items.AIR ? BuiltInRegistries.ITEM.getKey(order.waitFor()).toString() : "";
            String phase = order.phase().isEmpty() ? (order.waiting() ? "Ждёт" : "Прикидывает, из чего сделать") : order.phase();
            return new OrderState(
                open, mode, why, mineWhy, refusal, OrderState.CRAFT, order.itemId(), order.count(), Math.min(order.made(), order.count()), order.delivered(),
                phase, waitItem, order.waitCount(), order.askedName()
            );
        } else if (mine.active() && !mine.forCraft()) {
            Block block = mine.block();
            String item = block == null ? "" : BuiltInRegistries.ITEM.getKey(block.asItem()).toString();
            String phase = mine.waitingTool() ? "Ждёт инструмент" : "Добывает";
            String asker = mine.asker() == null || player.server.getPlayerList().getPlayer(mine.asker()) == null
                ? ""
                : player.server.getPlayerList().getPlayer(mine.asker()).getName().getString();
            return new OrderState(open, mode, why, mineWhy, refusal, OrderState.MINE, item, mine.want(), mine.mined(), 0, phase, "", 0, asker);
        } else {
            return new OrderState(open, mode, why, mineWhy, refusal, "", "", 0, 0, 0, "", "", 0, "");
        }
    }

    // ---- причины ----

    /** Почему заказ на вещь сейчас не принять (по-русски, для серой кнопки), или пустая строка. */
    static String craftCannot(ServerPlayer player, BoryaEntity borya) {
        if (borya.craftOrder().active()) {
            return "Боря уже выполняет заказ";
        }

        return busy(player, borya);
    }

    static String mineCannot(ServerPlayer player, BoryaEntity borya) {
        if (borya.mineOrder().active() || borya.craftOrder().active()) {
            return "Боря уже выполняет заказ";
        }

        return busy(player, borya);
    }

    private static String busy(ServerPlayer player, BoryaEntity borya) {
        return player.distanceTo(borya) > FAR ? "Подойди к Боре поближе" : notFree(borya);
    }

    /** Почему Боря сейчас не возьмётся за заказ, где бы ни были игроки (и за пункт очереди), или пустая строка. */
    static String notFree(BoryaEntity borya) {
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
        } else if (borya.mineOrder().active() && !borya.mineOrder().forCraft()
            || borya.firewood() != null && borya.firewood().go2() && !borya.firewood().oneself
            || borya.ownMine().inTrip()
            || borya.foundFood() != null) {
            return "Боря занят другим поручением";
        } else {
            return "";
        }
    }

    // ---- запуск и отмена ----

    // Пустая строка - заказ принят, иначе почему нет (по-русски).
    private static String startCraft(ServerPlayer player, BoryaEntity borya, String id, int count) {
        Item item = CraftOrder.item(id);
        if (item == Items.AIR || count < 1 || count > CraftOrder.MOST) {
            return "Такую вещь не заказать";
        }

        String cannot = craftCannot(player, borya);
        if (!cannot.isEmpty()) {
            return cannot;
        }

        ServerLevel world3 = player.serverLevel();
        if (!CraftPlanner.knows(CraftPlanner.index(world3.getRecipeManager(), world3.registryAccess()), item)) {
            return "Боря не знает, как это сделать";
        }

        if (Foe.nearbyDangerous(borya)) {
            borya.answer2(Lines.FIGHT_DANGEROUS, player, Foe.toneRefusal(borya));
            return "Сейчас опасно";
        }

        if (!borya.craftOrder().start(player.getUUID(), player.getName().getString(), item, count)) {
            return "Такую вещь не заказать";
        }

        if (borya.switched("ходить за мной")) {
            borya.flip("ходить за мной", false);
        }

        borya.answer2(Lines.CRAFT_ORDER_START, player);
        McFriend.LOGGER.info("Боря: заказ — {} попросил {} × {}", new Object[]{player.getName().getString(), id, count});
        return "";
    }

    private static String startMine(ServerPlayer player, BoryaEntity borya, String id, int count) {
        Item item = CraftOrder.item(id);
        if (!(item instanceof BlockItem blockItem) || count < 1 || count > MINE_MOST) {
            return "Такой блок Боря не добывает";
        }

        String cannot = mineCannot(player, borya);
        if (cannot.isEmpty()) {
            cannot = MineOrderTask.cannotFor(borya, blockItem.getBlock(), "");
        }

        if (!cannot.isEmpty()) {
            return cannot;
        }

        if (Foe.nearbyDangerous(borya)) {
            borya.answer2(Lines.FIGHT_DANGEROUS, player, Foe.toneRefusal(borya));
            return "Сейчас опасно";
        }

        if (!borya.mineOrder().start(player.getUUID(), player.blockPosition(), blockItem.getBlock(), count)) {
            return "Такой блок Боря не добывает";
        }

        if (borya.switched("ходить за мной")) {
            borya.flip("ходить за мной", false);
        }

        borya.answer2(Lines.MINE_ORDER_START, player);
        McFriend.LOGGER.info("Боря: окно заказа — добыча {} × {}, попросил {}", new Object[]{id, count, player.getName().getString()});
        return "";
    }

    // ---- очередь ----

    // Поставить в очередь: пустая строка - поставлен, иначе почему нет (по-русски). Боря может быть занят или далеко:
    // за пункт он возьмётся сам, когда освободится (OrderQueue.next); здесь проверяется только сама вещь.
    private static String enqueue(ServerPlayer player, BoryaEntity borya, boolean craft, String id, int count) {
        Item item = CraftOrder.item(id);
        OrderQueue queue = borya.orderQueue();
        if (queue.full()) {
            return "Очередь полна";
        }

        if (craft) {
            ServerLevel world3 = player.serverLevel();
            if (item == Items.AIR || count < 1 || count > CraftOrder.MOST) {
                return "Такую вещь не заказать";
            } else if (!CraftPlanner.knows(CraftPlanner.index(world3.getRecipeManager(), world3.registryAccess()), item)) {
                return "Боря не знает, как это сделать";
            }
        } else if (!(item instanceof BlockItem blockItem) || count < 1 || count > MINE_MOST || MineOrder.unfit(blockItem.getBlock().defaultBlockState()) != null) {
            return "Такой блок Боря не добывает";
        }

        String kind = craft ? OrderQueue.CRAFT : OrderQueue.MINE;
        if (!queue.add(kind, item, count, player.getUUID(), player.getName().getString(), player.blockPosition())) {
            return craft ? "Такую вещь не заказать" : "Такой блок Боря не добывает";
        }

        McFriend.LOGGER.info("Боря: очередь заказов — {} поставил {} {} × {}", new Object[]{player.getName().getString(), kind, id, count});
        return "";
    }

    /** Убрать пункт очереди: может любой игрок. Попросивший узнаёт, кто убрал. */
    private static void dequeue(ServerPlayer player, BoryaEntity borya, int number) {
        OrderQueue.Entry removed = borya.orderQueue().remove(number);
        if (removed == null) {
            return;
        }

        McFriend.LOGGER.info("Боря: очередь заказов — {} убрал {} × {}", new Object[]{player.getName().getString(), removed.item(), removed.count()});
        ServerPlayer you = player.server.getPlayerList().getPlayer(removed.askedBy());
        if (you != null && !removed.askedBy().equals(player.getUUID())) {
            you.sendSystemMessage(
                Component.literal(PlayerLanguage.tr(you, "Боря, твой заказ из очереди убрал игрок") + " " + player.getName().getString() + ": ")
                    .append(new ItemStack(CraftOrder.item(removed.item())).getHoverName())
            );
        }
    }

    /** Отменить заказ: может любой игрок. Попросивший узнаёт, кто отменил. */
    static boolean cancel(ServerPlayer player, BoryaEntity borya) {
        CraftOrder order = borya.craftOrder();
        if (order.active()) {
            McFriend.LOGGER
                .info("Боря: заказ — {} отменил {} ({} из {})", new Object[]{player.getName().getString(), order.itemId(), order.made(), order.count()});
            // Бросить только дело заказа: «Поесть» и прочее своё он доделает (смотрим до CraftSupply.cancel - она
            // снимает пометку подзаказа).
            boolean orderTask = CraftSupply.orderTask(borya, order.sub(), borya.tasks().current());
            CraftSupply.cancel(borya, order.sub());
            String asker = order.askedName();
            UUID askedBy = order.askedBy();
            // Что заказ оставил плавиться в печке, он заберёт и вернёт вместе со взятым (CraftOrderTask.giveBack).
            order.cancelled();
            if (orderTask) {
                borya.tasks().interrupted(borya, "заказ отменили");
            }
            net.donila.friend.talk.Remark.say2(borya, Lines.CRAFT_ORDER_CANCEL, null, Set.of(), Set.of(), Map.of("кто", asker.isEmpty() ? player.getName().getString() : asker));
            ServerPlayer you = askedBy == null ? null : player.server.getPlayerList().getPlayer(askedBy);
            if (you != null && !askedBy.equals(player.getUUID())) {
                you.sendSystemMessage(Component.literal(PlayerLanguage.tr(you, "Боря, твой заказ отменил игрок") + " " + player.getName().getString()));
            }

            return true;
        }

        MineOrder mine = borya.mineOrder();
        if (mine.active()) {
            McFriend.LOGGER.info("Боря: окно заказа — «Хватит добывать»: {} {} из {}", new Object[]{mine.blockId(), mine.mined(), mine.want()});
            mine.cancel();
            borya.answer2(Lines.MINE_ORDER_STOP, player);
            return true;
        }

        return false;
    }
}
