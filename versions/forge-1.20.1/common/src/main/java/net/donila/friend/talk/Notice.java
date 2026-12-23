package net.donila.friend.talk;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

// Одна строка в чате о том, чем кончилось дело Бори (шахта, дрова, сбор, сундук, посадка) - никогда о ходе дела.
// Золотая черта и заголовок спереди отличают её от слов самого Бори. Получают тот, кто просил (где бы он ни был), и
// все игроки рядом с Борей: Боря один на всех. Каждому - на его языке (PlayerLanguage), названия вещей переводит клиент.
// По мотивам Velcheor137/borya_ai 1177f1a (chat/Notice, код DoNila).
public final class Notice {
    // Кто рядом с Борей, тот тоже видит итог
    static final double NEARBY = 24.0;
    private static final int GOLD = 0xC9A24A;
    private static final int TITLE = 0xFFD966;
    private static final int TEXT = 0xE6D7B8;
    private static final int DIM = 0x8C7A55;

    public enum Kind {
        MINE("⛏", "Шахта"),
        WOOD("♣", "Дрова"),
        GATHER("✦", "Сбор"),
        CHEST("■", "Сундук"),
        PLANT("❀", "Посадка");

        private final String sign;
        private final String title;

        Kind(String sign, String title) {
            this.sign = sign;
            this.title = title;
        }
    }

    private Notice() {
    }

    // parts - куски строки для этого игрока, их соединяет точка: «▌⛏ Шахта  Сырое железо ×8 · за 14 мин · несёт в сундук»
    public static void send(BoryaEntity who, UUID asker, Notice.Kind kind, Function<ServerPlayer, List<Component>> parts) {
        if (!(who.level() instanceof ServerLevel world3)) {
            return;
        }

        List<ServerPlayer> readers = new ArrayList<>();
        ServerPlayer asked = asker == null ? null : world3.getServer().getPlayerList().getPlayer(asker);
        if (asked != null) {
            readers.add(asked);
        }

        for (ServerPlayer near : world3.players()) {
            if (!readers.contains(near) && near.isAlive() && !near.isSpectator() && near.distanceTo(who) <= NEARBY) {
                readers.add(near);
            }
        }

        for (ServerPlayer reader : readers) {
            List<Component> line = parts.apply(reader);
            if (!line.isEmpty()) {
                reader.sendSystemMessage(line(reader, kind, line));
            }
        }
    }

    // Готовый кусок на языке игрока
    public static Component part(ServerPlayer player, String russian) {
        return Component.literal(PlayerLanguage.tr(player, russian));
    }

    // Кусок с числом: «за %s мин», «брёвна ×%s»
    public static Component part(ServerPlayer player, String russian, Object number) {
        return Component.literal(String.format(Locale.ROOT, PlayerLanguage.tr(player, russian), number));
    }

    // Вещи с числом: «Сырое железо ×8», название на языке клиента
    public static List<Component> things(Map<Item, Integer> things) {
        List<Component> parts = new ArrayList<>();
        for (Map.Entry<Item, Integer> thing : things.entrySet()) {
            parts.add(Component.empty().append(thing.getKey().getDescription()).append(" ×" + thing.getValue()));
        }

        return parts;
    }

    private static Component line(ServerPlayer player, Notice.Kind kind, List<Component> parts) {
        MutableComponent text = Component.empty();
        for (Component part : parts) {
            if (!text.getSiblings().isEmpty()) {
                text.append(Component.literal(" · ").withStyle(style -> style.withColor(DIM)));
            }

            text.append(part);
        }

        return Component.empty()
            .append(Component.literal("▌").withStyle(style -> style.withColor(GOLD)))
            .append(Component.literal(kind.sign + " " + PlayerLanguage.tr(player, kind.title) + "  ").withStyle(style -> style.withColor(TITLE)))
            .append(text.withStyle(style -> style.withColor(TEXT)));
    }
}
