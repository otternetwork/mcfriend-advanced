package net.donila.friend;

import static net.donila.friend.SavedTags.checkRoundTrip;
import static net.donila.friend.SavedTags.checkStored;
import static net.donila.friend.SavedTags.sorted;

import java.io.IOException;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeEvents;
import net.donila.friend.meter.Growth;
import net.donila.friend.meter.Meters;
import net.donila.friend.note.Notes;
import net.donila.friend.talk.Met;
import net.donila.friend.talk.Said;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Parts of Borya's own save outside his tasks: bed, home events, meters, growth, notes, what he said to whom. */
class BoryaSavesTest {
    /** Game time at loading; later times in a save are cut to it. */
    private static final long NOW = 100000L;

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static CompoundTag in(String key, CompoundTag inner) {
        CompoundTag tag = new CompoundTag();
        tag.put(key, inner);
        return tag;
    }

    private static ListTag strings(String... values) {
        ListTag list = new ListTag();
        for (String value : values) {
            list.add(StringTag.valueOf(value));
        }

        return list;
    }

    // ---- bed ----

    private static CompoundTag bedAgain(CompoundTag saved) {
        BoryaBed bed = new BoryaBed();
        bed.load(saved);
        CompoundTag again = new CompoundTag();
        bed.save(again);
        return again;
    }

    @Test
    void bed() throws Exception {
        CompoundTag bed = new CompoundTag();
        bed.putLong("где", new BlockPos(-1200, -40, 3456).asLong());
        bed.putBoolean("назначена", true);
        bed.putLong("держу", new BlockPos(17, 70, -90).asLong());
        bed.putLong("держу_сутки", 14L);
        bed.putString("несу", "minecraft:blue_bed");
        bed.putLong("откуда", new BlockPos(5, 6, 7).asLong());
        bed.putLong("куда", new BlockPos(-8, 90, 10).asLong());
        bed.putInt("смотрит", 3);
        checkRoundTrip("bed", in("Кровать", bed), BoryaSavesTest::bedAgain);
    }

    // ---- home events ----

    private static CompoundTag homeEventsAgain(CompoundTag saved) {
        HomeEvents events = new HomeEvents();
        events.load(saved, NOW);
        CompoundTag again = new CompoundTag();
        events.save(again);
        return again;
    }

    /** Looked-at cells are kept in a map: these two numbers come out of it in this order. */
    private static CompoundTag homePlace(
        double x, byte[] placed, long[] said, long postponed, int tier, String... marks
    ) {
        CompoundTag place = new CompoundTag();
        place.putDouble("x", x);
        place.putDouble("z", x + 0.25);
        place.put("метки", strings(marks));
        place.putByteArray("положен", placed);
        place.putLongArray("сказан", said);
        place.putLongArray("осмотрено", new long[]{3L, 5L});
        place.putIntArray("знаки", new int[]{310, -320});
        place.putLong("отложено", postponed);
        place.putByte("ступень", (byte)tier);
        return place;
    }

    @Test
    void homeEvents() throws Exception {
        ListTag places = new ListTag();
        places.add(homePlace(100.5, new byte[]{1, 1, 0}, new long[]{2000L, 3000L, -1L}, 4000L, 2, "кровать", "дверь"));
        places.add(homePlace(-200.5, new byte[]{1, 0, 0}, new long[]{5000L, -1L, -1L}, 6000L, 1, "сундук"));
        CompoundTag events = new CompoundTag();
        events.put("места", places);
        events.putLong("последнее", 7000L);
        checkRoundTrip("home_events", in("СобытияДома", events), BoryaSavesTest::homeEventsAgain);
    }

    /** Two older forms: places only listed as announced, and places with one flag instead of the arrays. */
    @Test
    void homeEventsOfOldBuilds() throws IOException {
        CompoundTag announced = new CompoundTag();
        announced.putDouble("x", 300.5);
        announced.putDouble("z", -301.5);
        ListTag announcedPlaces = new ListTag();
        announcedPlaces.add(announced);
        CompoundTag almost = new CompoundTag();
        almost.putDouble("x", 400.5);
        almost.putDouble("z", -401.5);
        almost.put("метки", strings("печка"));
        almost.putLong("первыйДосказан", 8000L);
        almost.putBoolean("почти", true);
        ListTag places = new ListTag();
        places.add(almost);
        CompoundTag events = new CompoundTag();
        events.put("объявлено", announcedPlaces);
        events.put("места", places);
        events.putLong("последнее", 9000L);
        checkStored("home_events_old_form", homeEventsAgain(in("СобытияДома", events)));
    }

    // ---- meters ----

    @Test
    void growth() throws Exception {
        CompoundTag growth = new CompoundTag();
        growth.putInt("бой", 11);
        growth.putInt("работа", 12);
        growth.putInt("еда", 13);
        growth.putInt("выстрелы", 14);
        checkRoundTrip("growth", in("Рост", growth), saved -> {
            Growth loaded = new Growth();
            loaded.load(saved);
            CompoundTag again = new CompoundTag();
            loaded.save(again);
            return again;
        });
    }

    @Test
    void meters() throws Exception {
        CompoundTag meters = new CompoundTag();
        meters.putDouble(Meters.SATIETY, 3.5);
        meters.putDouble(Meters.RELATIONS, 6.25);
        meters.putDouble(Meters.ATTENTION, 1.75);
        meters.putDouble(Meters.ENERGY, 8.5);
        checkRoundTrip("meters", in("Показатели", meters), saved -> {
            Meters loaded = Meters.forBorya(0.5, 0.2, 0.1);
            loaded.load(saved);
            CompoundTag again = new CompoundTag();
            loaded.save(again);
            return again;
        });
    }

    // ---- notes and speech ----

    /** Only notes that are on are saved. */
    @Test
    void notes() throws Exception {
        CompoundTag notes = new CompoundTag();
        notes.putBoolean("первая", true);
        notes.putBoolean("вторая", true);
        checkRoundTrip("notes", in("Заметки", notes), saved -> {
            Notes loaded = new Notes();
            loaded.load(saved);
            CompoundTag again = new CompoundTag();
            loaded.save(again);
            return again;
        });
    }

    private static CompoundTag metAgain(CompoundTag saved) {
        Met met = new Met();
        met.load(saved);
        CompoundTag again = new CompoundTag();
        met.save(again);
        return sorted(again);
    }

    @Test
    void met() throws Exception {
        CompoundTag counts = new CompoundTag();
        counts.putInt("minecraft:cow", 21);
        counts.putInt("minecraft:fox", 22);
        CompoundTag decks = new CompoundTag();
        decks.put("minecraft:cow", strings("Му", "Корова"));
        decks.put("minecraft:fox", strings("Лиса"));
        CompoundTag last = new CompoundTag();
        last.putString("minecraft:cow", "Опять корова");
        last.putString("minecraft:fox", "Опять лиса");
        CompoundTag met = new CompoundTag();
        met.put("сколько", counts);
        met.put("один раз", strings("Привет", "Пока"));
        met.put("колода", decks);
        met.put("прошлая", last);
        checkRoundTrip("met", sorted(in("Встречи", met)), BoryaSavesTest::metAgain);
    }

    @Test
    void said() throws Exception {
        CompoundTag times = new CompoundTag();
        times.putLong("minecraft:cow", 1000L);
        times.putLong("mcfriend:rain_start", 2000L);
        checkRoundTrip("said", in("Молчание", times), saved -> {
            Said loaded = new Said();
            loaded.load(saved, NOW);
            CompoundTag again = new CompoundTag();
            loaded.save(again);
            return again;
        });
    }
}
