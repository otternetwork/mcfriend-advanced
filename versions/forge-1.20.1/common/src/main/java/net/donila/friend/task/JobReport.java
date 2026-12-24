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

// Итоги дел Бори одной строкой в чат (talk/Notice) - только о делах, которые просил игрок (колесо, просьба): поход
// в шахту и дрова; куда ушла руда (в руки, в сундук), сказано в строке похода. Свои дела Бори (сбор и посадка
// саженцев, руда и лишнее в сундук сами по себе) строки не получают - только лог: на общем сервере это был бы спам.
// По мотивам Velcheor137/borya_ai 1177f1a (HimselfIntoMine.tellTrip, Wood.tellWood, код DoNila).
final class JobReport {
    private JobReport() {
    }

    // Поход в шахту: руда при нём (и находки), сколько минут, почему вернулся, куда руда.
    // givesTo - кому отдаёт в руки, null - не отдаёт; where - куда несёт, если не в руки.
    // Находки (MiningFinds) в руки не отдаются (OreForYou), они идут в сундук дома (OreIntoChest), а без дома остаются
    // у него: когда руда идёт не туда же, они - отдельным куском со своим «куда».
    static void trip(BoryaEntity who, ServerLevel world3, OwnMine.Expedition p, Player givesTo, String where) {
        Map<Item, Integer> ore = who.pickaxe().own2(who);
        boolean findsToChest = who.home().home() != null;
        Map<Item, Integer> finds = new LinkedHashMap<>();
        if (givesTo != null || !findsToChest) {
            for (Item find : MiningFinds.ITEMS) {
                Integer howMany = ore.remove(find);
                if (howMany != null) {
                    finds.put(find, howMany);
                }
            }
        }

        String whySo = whySoHome(p.throwName);
        // Поход без просившего - его собственный, о нём только лог
        if (p.whose == null || ore.isEmpty() && finds.isEmpty() && whySo.isEmpty()) {
            return;
        }

        long minutes = Math.max(1L, (world3.getGameTime() - p.began) / 1200L);
        UUID givesToId = givesTo == null ? null : givesTo.getUUID();
        String givesToName = givesTo == null ? "" : givesTo.getName().getString();
        Notice.send(who, p.whose, Notice.Kind.MINE, reader -> {
            List<Component> parts = new ArrayList<>(Notice.things(ore));
            if (parts.isEmpty() && finds.isEmpty()) {
                parts.add(Notice.part(reader, "без руды"));
            }

            parts.add(Notice.part(reader, "за %s мин", minutes));
            if (!whySo.isEmpty()) {
                parts.add(Notice.part(reader, whySo));
            }

            if (givesToId != null) {
                if (!ore.isEmpty()) {
                    parts.add(reader.getUUID().equals(givesToId) ? Notice.part(reader, "отдаёт тебе") : Notice.part(reader, "отдаёт: %s", givesToName));
                }
            } else if (!where.isEmpty()) {
                parts.add(Notice.part(reader, where));
            }

            if (!finds.isEmpty()) {
                parts.addAll(Notice.things(finds));
                parts.add(Notice.part(reader, findsToChest ? "несёт в сундук" : "оставил себе"));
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
            case "много вырыл" -> "далеко закопался";
            case "нет нужной руды" -> "нужной руды не нашёл";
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

    // Дрова, которые просил игрок: свои дрова Бори (oneself) и помощь, о которой не просили (help), строки не стоят
    static void wood(BoryaEntity who, Request r2, int logs, String where) {
        if (logs > 0 && !r2.oneself && !r2.help && r2.whose != null) {
            Notice.send(who, r2.whose, Notice.Kind.WOOD, reader -> List.of(Notice.part(reader, "брёвна ×%s", logs), Notice.part(reader, where)));
        }
    }
}
