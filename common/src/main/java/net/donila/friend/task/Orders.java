package net.donila.friend.task;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.meter.Tiredness;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Заказы для сервера: пункты колеса («Сделай вещь…», «Отмени заказ»), окно заказа (что заказать, что идёт, почему
 * нельзя) и его сообщения. Заказ общий: смотреть и отменять может любой игрок рядом, попросивший только получает
 * сделанное. Сервер проверяет всё заново: Борю рядом, вещь, число, причины. В 1.20.1 тут же заказ добычи («Добудь
 * блок…», вкладка «Добыть»); в 1.21.1 заказа добычи пока нет.
 */
public final class Orders {
    public static final String OPEN = "заказ_окно";
    public static final String CANCEL = "заказ_отмена";
    static final double FAR = 32.0;
    static final long BETWEEN = 10L;
    private static final Map<UUID, Long> WATCHERS = new HashMap<>();
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();
    private static final Map<UUID, String> REFUSAL = new HashMap<>();

    private Orders() {
    }

    public static void register() {
        Platform.get().network().c2s(OrderAsk.TYPE, OrderAsk.CODEC);
        Platform.get().network().s2c(OrderState.TYPE, OrderState.CODEC);
        Platform.get().network().onServer(OrderAsk.TYPE, (ask, context) -> context.execute(() -> asked(context.player(), ask)));
        Platform.get().events().serverTickEnd(Orders::tick);
        Platform.get().events().playerDisconnect((player, server) -> {
            WATCHERS.remove(player.getUUID());
            LAST_ACTION.remove(player.getUUID());
            REFUSAL.remove(player.getUUID());
        });
    }

    // ---- колесо ----

    /** Пункты папки «Поручения…»: окно заказа (с ходом заказа, если он идёт) и отмена. */
    public static void wheel(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer) {
        CraftOrder order = borya.craftOrder();
        if (order.active()) {
            String label = String.format(Locale.ROOT, PlayerLanguage.tr(player, "Заказ: %d из %d"), Math.min(order.made(), order.count()), order.count());
            answer.add(new WheelShow.Answer(OPEN, label, true, "", Wheel.ASKED));
            answer.add(new WheelShow.Answer(CANCEL, "Отмени заказ", true, "", Wheel.ASKED));
        } else {
            answer.add(new WheelShow.Answer(OPEN, "Сделай вещь…", true, "", Wheel.ASKED));
        }
    }

    public static boolean isChoice(String id) {
        return OPEN.equals(id) || CANCEL.equals(id);
    }

    public static boolean choice(ServerPlayer player, BoryaEntity borya, String id) {
        if (CANCEL.equals(id)) {
            return cancel(player, borya);
        }

        WATCHERS.put(player.getUUID(), player.serverLevel().getGameTime());
        Platform.get().sendToPlayer(player, state(player, borya, true));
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
            case OrderAsk.WATCH -> WATCHERS.put(player.getUUID(), now2);
            case OrderAsk.CLOSE -> {
                WATCHERS.remove(player.getUUID());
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
                } else if (ask.action() == OrderAsk.CANCEL) {
                    cancel(player, borya);
                    REFUSAL.remove(player.getUUID());
                }
            }
        }

        if (borya != null) {
            Platform.get().sendToPlayer(player, state(player, borya, false));
        }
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
            } else {
                Platform.get().sendToPlayer(player, state(player, borya, false));
            }
        }
    }

    static OrderState state(ServerPlayer player, BoryaEntity borya, boolean open) {
        String why = craftCannot(player, borya);
        String refusal = REFUSAL.getOrDefault(player.getUUID(), "");
        CraftOrder order = borya.craftOrder();
        if (order.active()) {
            String waitItem = order.waiting() && order.waitFor() != Items.AIR ? BuiltInRegistries.ITEM.getKey(order.waitFor()).toString() : "";
            String phase = order.phase().isEmpty() ? (order.waiting() ? "Ждёт" : "Прикидывает, из чего сделать") : order.phase();
            return new OrderState(
                open, 0, why, "", refusal, OrderState.CRAFT, order.itemId(), order.count(), Math.min(order.made(), order.count()), order.delivered(),
                phase, waitItem, order.waitCount(), order.askedName()
            );
        } else {
            return new OrderState(open, 0, why, "", refusal, "", "", 0, 0, 0, "", "", 0, "");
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

    private static String busy(ServerPlayer player, BoryaEntity borya) {
        if (player.distanceTo(borya) > FAR) {
            return "Подойди к Боре поближе";
        } else if (borya.conduct() == BoryaEntity.SeeOff.CONDUCT) {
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

    /** Отменить заказ: может любой игрок. Попросивший узнаёт, кто отменил. */
    static boolean cancel(ServerPlayer player, BoryaEntity borya) {
        CraftOrder order = borya.craftOrder();
        if (!order.active()) {
            return false;
        }

        McFriend.LOGGER
            .info("Боря: заказ — {} отменил {} ({} из {})", new Object[]{player.getName().getString(), order.itemId(), order.made(), order.count()});
        CraftSupply.cancel(borya, order.sub());
        String asker = order.askedName();
        UUID askedBy = order.askedBy();
        order.clear();
        borya.tasks().interrupted(borya, "заказ отменили");
        net.donila.friend.talk.Remark.say2(borya, Lines.CRAFT_ORDER_CANCEL, null, Set.of(), Set.of(), Map.of("кто", asker.isEmpty() ? player.getName().getString() : asker));
        ServerPlayer you = askedBy == null ? null : player.server.getPlayerList().getPlayer(askedBy);
        if (you != null && !askedBy.equals(player.getUUID())) {
            you.sendSystemMessage(Component.literal(PlayerLanguage.tr(you, "Боря, твой заказ отменил игрок") + " " + player.getName().getString()));
        }

        return true;
    }
}
