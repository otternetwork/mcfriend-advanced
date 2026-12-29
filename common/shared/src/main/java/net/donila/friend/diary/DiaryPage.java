package net.donila.friend.diary;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.EntityType;

// Одна страница дневника Бори (DiaryBook): что было за игровой день. Текст - ключи перевода с русским запасным текстом,
// поэтому каждый читает страницу на своём языке (книга - JSON-компоненты, перевод делает клиент читающего).
// Страница книги вмещает 14 строк: заголовок, до трёх событий, погода и подпись - события короткие.
final class DiaryPage {
    static final int EVENTS = 3;

    static final String DIAMONDS = "diamonds";
    static final String MOBS = "mobs";
    static final String LAVA = "lava";
    static final String GIFTS = "gifts";
    static final String THUNDER = "thunder";
    static final String RAIN = "rain";
    static final String SNOW = "snow";

    /** События дня в порядке важности: на страницу попадают первые EVENTS из случившихся. */
    private static final List<Line> ORDER = List.of(
        new Line(DIAMONDS, "Нашёл алмазы: %s. Красивые. Общие."),
        new Line("unconscious", "Упал без сознания. Было темно."),
        new Line(LAVA, "Лава обидела. Счёт: лава %s, я 0."),
        new Line(MOBS, "Победил мобов: %s. Последний: %s."),
        new Line("home", "У нас теперь дом. Настоящий."),
        new Line("first_snow", "Первый снег! Лапы мёрзнут."),
        new Line("boom", "Рядом бахнуло. Я не испугался. Почти."),
        new Line("tnt", "Кто-то поджёг динамит. Я убежал. Умно."),
        new Line("faint", "Упал в обморок. Силы кончились."),
        new Line("carcass", "Принесли целую тушу. Праздник."),
        new Line("strange", "Было что-то жуткое. Не буду писать."),
        new Line("bed_broken", "Сломали мою кровать. Записал обиду."),
        new Line("bed_taken", "Кто-то спал в моей кровати. Помню."),
        new Line("water", "Упал в воду. Мокрый кот - грустный кот."),
        new Line("fire_water", "Горел. Прыгнул в воду. Живой."),
        new Line(GIFTS, "Мне дарили вещи: %s. Приятно."),
        new Line("harvest", "Собирал урожай. Хозяйственный."),
        new Line("hid", "Прятался от дождя. Сухой.")
    );

    /** Событие журнала Бори (Diary, поле «что») -> событие страницы. */
    static final Map<String, String> FROM_DIARY = Map.ofEntries(
        Map.entry("без сознания", "unconscious"),
        Map.entry("обморок", "faint"),
        Map.entry("вздрогнул", "boom"),
        Map.entry("игрок поджёг динамит", "tnt"),
        Map.entry("дом стал", "home"),
        Map.entry("первый снег", "first_snow"),
        Map.entry("принесли целую тушу", "carcass"),
        Map.entry("странная встреча", "strange"),
        Map.entry("сломали мою кровать", "bed_broken"),
        Map.entry("ты лёг в мою кровать", "bed_taken"),
        Map.entry("упал в воду", "water"),
        Map.entry("прыгнул в воду от огня", "fire_water"),
        Map.entry("собрал помидоры", "harvest"),
        Map.entry("собрал дикое растение", "harvest"),
        Map.entry("собрал виноград", "harvest"),
        Map.entry("спрятался от дождя", "hid"),
        Map.entry("игрок дал", GIFTS)
    );

    private DiaryPage() {
    }

    static Component title() {
        return Component.translatableWithFallback("mcfriend.diary_book.title", "Дневник Бори");
    }

    /** Страница дня day (номер игрового дня с нуля) из счётчиков today; lastMob - id типа последнего побеждённого. */
    static Component compose(long day, Map<String, Integer> today, String lastMob) {
        MutableComponent page = Component.empty();
        page.append(Component.translatableWithFallback("mcfriend.diary_book.day", "День %s", String.valueOf(day + 1)));
        page.append("\n\n");
        int written = 0;
        for (Line line : ORDER) {
            Integer count = today.get(line.event());
            if (count == null || written >= EVENTS) {
                continue;
            }

            page.append(line.text(count, mobName(lastMob))).append("\n");
            written++;
        }

        Component weather = weather(today);
        if (written == 0 && weather == null) {
            page.append(text("boring", "Скучный день. Это тоже запись. Я решил.")).append("\n");
        }

        if (weather != null) {
            page.append(weather).append("\n");
        }

        page.append("\n").append(text("sign", "- Боря"));
        return page;
    }

    private static Component weather(Map<String, Integer> today) {
        if (today.containsKey(THUNDER)) {
            return text(THUNDER, "Гроза. Не боюсь. Просто записал.");
        } else if (today.containsKey(SNOW)) {
            return text(SNOW, "Шёл снег. Красиво и холодно.");
        } else if (today.containsKey(RAIN)) {
            return text(RAIN, "Был дождь. Пахло мокрой травой.");
        } else {
            return null;
        }
    }

    private static Component mobName(String lastMob) {
        Optional<EntityType<?>> type = EntityType.byString(lastMob);
        return type.isPresent() ? type.get().getDescription() : Component.literal("?");
    }

    private static Component text(String event, String russian, Object... with) {
        return Component.translatableWithFallback("mcfriend.diary_book." + event, russian, with);
    }

    private record Line(String event, String russian) {
        Component text(int count, Component mob) {
            if (MOBS.equals(this.event)) {
                return DiaryPage.text(this.event, this.russian, String.valueOf(count), mob);
            }

            return this.russian.contains("%s")
                ? DiaryPage.text(this.event, this.russian, String.valueOf(count))
                : DiaryPage.text(this.event, this.russian);
        }
    }
}
