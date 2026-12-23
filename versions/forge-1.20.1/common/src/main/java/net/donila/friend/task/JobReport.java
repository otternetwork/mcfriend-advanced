package net.donila.friend.task;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.talk.Notice;
import net.donila.friend.wood.Request;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

// Итоги дел Бори одной строкой в чат (talk/Notice): поход в шахту, дрова, сбор саженцев, сундук, посадка.
// По мотивам Velcheor137/borya_ai 1177f1a (HimselfIntoMine.tellTrip, Wood.tellWood, код DoNila).
final class JobReport {
    private JobReport() {
    }

    // Поход в шахту: руда при нём (и находки), сколько минут, почему вернулся, куда руда.
    // givesTo - кому отдаёт в руки, null - не отдаёт; where - куда несёт, если не в руки.
    static void trip(BoryaEntity who, ServerLevel world3, OwnMine.Expedition p, Player givesTo, String where) {
        Map<Item, Integer> ore = who.pickaxe().own2(who);
        String whySo = whySoHome(p.throwName);
        if (ore.isEmpty() && whySo.isEmpty()) {
            return;
        }

        long minutes = Math.max(1L, (world3.getGameTime() - p.began) / 1200L);
        UUID givesToId = givesTo == null ? null : givesTo.getUUID();
        String givesToName = givesTo == null ? "" : givesTo.getName().getString();
        Notice.send(who, p.whose, Notice.Kind.MINE, reader -> {
            List<Component> parts = new ArrayList<>(Notice.things(ore));
            if (parts.isEmpty()) {
                parts.add(Notice.part(reader, "без руды"));
            }

            parts.add(Notice.part(reader, "за %s мин", minutes));
            if (!whySo.isEmpty()) {
                parts.add(Notice.part(reader, whySo));
            }

            if (givesToId != null) {
                parts.add(reader.getUUID().equals(givesToId) ? Notice.part(reader, "отдаёт тебе") : Notice.part(reader, "отдаёт: %s", givesToName));
            } else if (!where.isEmpty()) {
                parts.add(Notice.part(reader, where));
            }

            return parts;
        });
    }

    // Почему вернулся, словами для игрока; пусто, когда сделал, что просили
    static String whySoHome(String throwName) {
        return switch (throwName) {
            case "устал" -> "устал";
            case "нет кирки" -> "без кирки";
            case "голоден" -> "проголодался";
            case "мало здоровья" -> "ранен";
            case "злые" -> "внизу злые мобы";
            case "мешок полон" -> "мешок полон";
            case "20 минут" -> "вышло время";
            case "застрял" -> "застрял";
            case "нет места" -> "негде копать вход";
            case "лестницу завалило", "до шахты не дойти" -> "до шахты не дойти";
            case "нет блоков" -> "нечего подложить под ноги";
            case "дно", "лестница упёрлась" -> "дальше копать некуда";
            case "хватит", "не надо", "за мной" -> "позвали назад";
            case "ты уходишь" -> "игрок ушёл";
            default -> "";
        };
    }

    // Дрова, которые просил игрок: свои мелкие дела Бори строки не стоят
    static void wood(BoryaEntity who, Request r2, int logs, String where) {
        if (logs > 0 && !r2.oneself && r2.whose != null) {
            Notice.send(who, r2.whose, Notice.Kind.WOOD, reader -> List.of(Notice.part(reader, "брёвна ×%s", logs), Notice.part(reader, where)));
        }
    }

    // Собрал саженцы у срубленных деревьев
    static void gathered(BoryaEntity who, int saplings) {
        if (saplings > 0) {
            Notice.send(who, null, Notice.Kind.GATHER, reader -> List.of(Notice.part(reader, "собрал саженцев: %s", saplings)));
        }
    }

    // Посадил саженцы в роще или у срубленного дерева
    static void planted(BoryaEntity who, int saplings) {
        if (saplings > 0) {
            Notice.send(who, null, Notice.Kind.PLANT, reader -> List.of(Notice.part(reader, "посадил саженцев: %s", saplings)));
        }
    }

    // Положил руду и находки в сундук дома: before и after - что нёс до сундука и после (OreIntoChest.carry)
    static void chest(BoryaEntity who, Map<Item, Integer> before, Map<Item, Integer> after) {
        Map<Item, Integer> put = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> carried : before.entrySet()) {
            int laid = carried.getValue() - after.getOrDefault(carried.getKey(), 0);
            if (laid > 0) {
                put.put(carried.getKey(), laid);
            }
        }

        if (!put.isEmpty()) {
            Notice.send(who, null, Notice.Kind.CHEST, reader -> {
                List<Component> parts = new ArrayList<>(Notice.things(put));
                parts.add(Notice.part(reader, "положил в сундук"));
                return parts;
            });
        }
    }
}
