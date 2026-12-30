package net.donila.friend.diary;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.donila.friend.McFriend;
import net.donila.friend.drop.Drops;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.item.StoredItems;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.donila.friend.talk.PlayerLanguage;
import net.donila.friend.task.HandOver;
import net.donila.friend.task.Inventory;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.biome.Biome;

// Дневник Бори, по мотивам artemsavostin2932-wq/mcfriend-advanced DiaryBook.java (черновик под
// 1.21, не собирался; перенесён из 1.20.1, книга - компоненты WritableBookContent/WrittenBookContent). Любой игрок дарит Боре книгу с пером (бросает, как любой подарок) - Боря держит её у себя, не в
// мешке, и в конце каждого игрового дня пишет страницу: алмазы, побеждённые мобы, лава, погода и события его журнала
// (Diary: обморок, взрыв рядом, новый дом, первый снег...). Страниц не больше PAGES. Отдаёт книгу подписанной
// (written_book, автор Боря): по колесу «Отдай дневник» любому игроку рядом, а исписав всё - сам ближайшему игроку.
// Хозяина у дневника нет. Свои страницы игрока в книге остаются как были, Борины идут после них. Умер по-настоящему -
// роняет дневник вместе с мешком. Выключатель diaryBook: без него новые книги не берёт и не пишет, отдать можно.
public final class DiaryBook {
    public static final String ID = "diaryBook";
    public static final String GIVE_BACK = "дневник_отдай";
    static final int PAGES = 12;
    /** Сколько страниц держит книга в ванили. */
    static final int BOOK_PAGES = 100;
    static final int EVERY = 100;
    /** Лава жжёт каждые полсекунды: одно попадание в лаву - один раз в счёт, пока не выберется на 10 с. */
    static final long LAVA_AGAIN = 200L;
    private static final String KEY = "mcfriendDiaryBook";
    private static final String KEY_UNREAD = "mcfriendDiaryBookUnread";
    private static final String[] TAKES = new String[]{
        "Это мне книга? Буду вести дневник!",
        "Дневник! Буду писать каждый день. Не подглядывай."
    };
    private static final String[] GIVES = new String[]{
        "Вот мой дневник. Только не смейся.",
        "Держи. Там всё правда."
    };
    private static final String[] ALREADY = new String[]{
        "У меня уже есть дневник. Держи обратно."
    };
    private static final String[] NO_ROOM = new String[]{
        "Тут уже всё исписано. Держи обратно."
    };
    private static final String[] EMPTY = new String[]{
        "Я ещё ничего не написал. Держи обратно."
    };
    private static final String[] FULL = new String[]{
        "Дневник кончился. Держи, читай. Только не смейся."
    };

    private ItemStack book = ItemStack.EMPTY;
    /** Борины страницы - JSON-компоненты, как в подписанной книге. */
    private final ListTag pages = new ListTag();
    private long day = Long.MIN_VALUE;
    private final Map<String, Integer> today = new LinkedHashMap<>();
    private String lastMob = "";
    /** До какого номера записи журнала уже посчитано; -1 - не знаю (только что дали книгу или загрузили мир). */
    private long seen = -1L;
    private long lavaIn = Long.MIN_VALUE;
    /**
     * Whole saved diaries whose book cannot be read (its mod was removed): written back as they were. He may be given
     * a new book meanwhile; the old diary then waits here even when it is readable again, until that one is given back.
     */
    private final List<CompoundTag> unread = new ArrayList<>();

    public static void register() {
        FriendModules.define(ID, "true");
    }

    private static boolean on() {
        return FriendModules.option(ID, true);
    }

    /** Мобы, которых победил сам Боря, и лава, которая его обожгла. */
    public static void registerEvents() {
        Platform.get().events().livingDeath((who, source) -> {
            if (who instanceof Enemy && source.getEntity() instanceof BoryaEntity borya) {
                borya.diaryBook().defeated(who);
            }
        });
        Platform.get().events().livingDamaged((who, source, base, howMany, blocked) -> {
            if (who instanceof BoryaEntity borya && source.is(DamageTypes.LAVA)) {
                borya.diaryBook().burned(borya.level().getGameTime());
            }
        });
    }

    public boolean has() {
        return !this.book.isEmpty();
    }

    private boolean full() {
        return this.pages.size() >= this.limit();
    }

    /** Сколько страниц Боря может написать в эту книгу: PAGES, если хватит места после страниц игрока. */
    private int limit() {
        return Math.min(PAGES, BOOK_PAGES - ownPages(this.book).size());
    }

    private static List<String> ownPages(ItemStack book) {
        WritableBookContent content = book.get(DataComponents.WRITABLE_BOOK_CONTENT);
        return content == null ? List.of() : content.getPages(false).toList();
    }

    private void count(String event, int howMany) {
        if (this.has() && this.day != Long.MIN_VALUE) {
            this.today.merge(event, howMany, Integer::sum);
        }
    }

    void defeated(LivingEntity mob) {
        this.count(DiaryPage.MOBS, 1);
        this.lastMob = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
    }

    void burned(long now) {
        boolean firstHit = this.lavaIn == Long.MIN_VALUE;
        if (firstHit || now - this.lavaIn > LAVA_AGAIN) {
            this.count(DiaryPage.LAVA, 1);
        }

        this.lavaIn = now;
    }

    /** Выкопал руду (Mines, HimselfIntoMine): в мешок пришло howMany штук what. */
    public void mined(Item what, int howMany) {
        if (what == Items.DIAMOND) {
            this.count(DiaryPage.DIAMONDS, howMany);
        }
    }

    /** Игрок дал вещь, она уже в мешке. Книга с пером - дневник; остальное не трогает. */
    public static void pickedUp(BoryaEntity who, Drops.Taken taken) {
        ItemStack what = taken.what();
        Player from = taken.from();
        if (from == null || !what.is(Items.WRITABLE_BOOK) || !on()) {
            return;
        }

        DiaryBook diary = who.diaryBook();
        ItemStack one = what.copyWithCount(1);
        if (diary.has()) {
            handBack(who, one, from, ALREADY, "дневник уже есть");
            return;
        }

        if (ownPages(one).size() >= BOOK_PAGES) {
            handBack(who, one, from, NO_ROOM, "книга исписана");
            return;
        }

        ItemStack taken2 = Toss.take(who.bag(), one, 1);
        if (taken2.isEmpty()) {
            McFriend.LOGGER.info("Боря: дневник — книги в мешке уже нет, не взял");
            return;
        }

        diary.clear();
        diary.book = taken2;
        who.eyes().lookedAround2(from.getEyePosition(), 30);
        who.bubble().say2(TAKES[who.getRandom().nextInt(TAKES.length)]);
        McFriend.LOGGER.info("Боря: дневник — книгу дал {}, пишу до {} страниц", from.getName().getString(), diary.limit());
    }

    private static void handBack(BoryaEntity who, ItemStack one, Player to, String[] lines, String why) {
        ItemStack back = Toss.take(who.bag(), one, 1);
        if (back.isEmpty()) {
            return;
        }

        who.eyes().lookedAround2(to.getEyePosition(), 30);
        HandOver.underFeet(who, back, to);
        who.bubble().say2(lines[who.getRandom().nextInt(lines.length)]);
        McFriend.LOGGER.info("Боря: дневник — книгу от {} отдал обратно: {}", to.getName().getString(), why);
    }

    /** Раз в EVERY тиков: погода, новые записи журнала, конец дня - страница, книга полна - отдать. */
    public void tick(BoryaEntity who) {
        if (!this.has() || who.tickCount % EVERY != 0 || !(who.level() instanceof ServerLevel world3)) {
            return;
        }

        if (this.full()) {
            this.handOverFull(who);
            return;
        }

        if (!on()) {
            return;
        }

        // Сначала дочитать журнал за уходящий день, потом перевернуть страницу, погоду - уже за новый.
        this.read(who);
        long nowDay = Math.floorDiv(world3.getDayTime(), Diary.DAY_LENGTH);
        if (this.day == Long.MIN_VALUE) {
            this.day = nowDay;
        } else if (nowDay != this.day) {
            this.write(who);
            this.day = nowDay;
            if (this.full()) {
                this.handOverFull(who);
                return;
            }
        }

        this.weather(who, world3);
    }

    private void weather(BoryaEntity who, ServerLevel world3) {
        if (world3.isThundering()) {
            this.today.put(DiaryPage.THUNDER, 1);
        } else if (world3.isRaining()) {
            BlockPos where = who.blockPosition();
            Biome.Precipitation fall = world3.getBiome(where).value().getPrecipitationAt(where);
            if (fall == Biome.Precipitation.SNOW) {
                this.today.put(DiaryPage.SNOW, 1);
            } else if (fall == Biome.Precipitation.RAIN) {
                this.today.put(DiaryPage.RAIN, 1);
            }
        }
    }

    /** Новые записи журнала. Журнал помнит сутки, а читаем раз в 5 с - ничего не теряется. */
    private void read(BoryaEntity who) {
        List<Diary.Entry> entries = who.diary().all(who.level().getGameTime());
        long newest = entries.isEmpty() ? 0L : entries.get(0).id();
        if (this.seen >= 0L) {
            for (Diary.Entry entry : entries) {
                if (entry.id() <= this.seen) {
                    break;
                }

                String event = DiaryPage.FROM_DIARY.get(entry.what());
                if (event == null || DiaryPage.GIFTS.equals(event) && "minecraft:writable_book".equals(entry.thing())) {
                    continue;
                }

                this.today.merge(event, DiaryPage.GIFTS.equals(event) ? entry.count() : 1, Integer::sum);
            }
        }

        this.seen = Math.max(this.seen, newest);
    }

    /** Страница за прошедший день. */
    private void write(BoryaEntity who) {
        Component page = DiaryPage.compose(this.day, this.today, this.lastMob);
        this.pages.add(StringTag.valueOf(Component.Serializer.toJson(page, who.registryAccess())));
        McFriend.LOGGER.info("Боря: дневник — записал день {} ({}), страниц {}/{}", this.day + 1, this.today, this.pages.size(), this.limit());
        this.today.clear();
        this.lastMob = "";
    }

    private void handOverFull(BoryaEntity who) {
        if (who.isSleeping() || who.inFaint() || who.perished()) {
            return;
        }

        Player near = Inventory.you(who);
        // Бросить нельзя, а места у игрока нет: книга остаётся у Бори до следующего раза.
        if (near != null && !HandOver.full(who, near, new ItemStack(Items.WRITTEN_BOOK))) {
            this.handOver(who, near, FULL);
        }
    }

    /** Подписанная книга: страницы игрока как были, за ними Борины. Без Бориных страниц - книга как дали. */
    private ItemStack signed(HolderLookup.Provider registries, Player reader) {
        if (this.pages.isEmpty()) {
            return this.book.copy();
        }

        List<Filterable<Component>> all = new ArrayList<>();
        for (String own : ownPages(this.book)) {
            all.add(Filterable.passThrough(Component.literal(own)));
        }

        for (Tag page : this.pages) {
            Component text = Component.Serializer.fromJson(page.getAsString(), registries);
            all.add(Filterable.passThrough(text == null ? Component.empty() : text));
        }

        ItemStack written = new ItemStack(Items.WRITTEN_BOOK);
        String author = reader == null ? "Боря" : PlayerLanguage.tr(reader, "Боря");
        written.set(DataComponents.WRITTEN_BOOK_CONTENT,
            new WrittenBookContent(Filterable.passThrough("Дневник Бори"), author, 0, all, true));
        written.set(DataComponents.CUSTOM_NAME, DiaryPage.title());
        return written;
    }

    private void handOver(BoryaEntity who, Player to, String[] lines) {
        ItemStack out = this.signed(who.registryAccess(), to);
        int written = this.pages.size();
        this.clear();
        who.eyes().lookedAround2(to.getEyePosition(), 30);
        HandOver.underFeet(who, out, to);
        who.bubble().say2(lines[who.getRandom().nextInt(lines.length)]);
        McFriend.LOGGER.info("Боря: дневник — отдал {}, его страниц {}", to.getName().getString(), written);
    }

    private void clear() {
        this.book = ItemStack.EMPTY;
        this.pages.clear();
        this.today.clear();
        this.lastMob = "";
        this.day = Long.MIN_VALUE;
        this.seen = -1L;
    }

    public static void wheel(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer, String wait) {
        if (!borya.diaryBook().has()) {
            return;
        }

        String cannot = borya.inFaint()
            ? "Боря в обмороке"
            : (borya.isSleeping() ? "Боря спит" : (player.distanceTo(borya) > Wheel.HAND ? "Подойди к нему" : wait));
        answer.add(new WheelShow.Answer(GIVE_BACK, "Отдай дневник", cannot.isEmpty(), cannot, Wheel.INTERACTION));
    }

    /** Колесо «Отдай дневник»: сегодняшний день, если в нём что-то было, дописывает и отдаёт книгу тому, кто попросил. */
    public static boolean giveBack(BoryaEntity who, Player to) {
        DiaryBook diary = who.diaryBook();
        if (!diary.has()) {
            return false;
        }

        if (HandOver.full(who, to, new ItemStack(Items.WRITTEN_BOOK))) {
            McFriend.LOGGER.info("Боря: дневник — не отдал: у {} нет места", to.getName().getString());
            return false;
        }

        if (!diary.today.isEmpty() && diary.day != Long.MIN_VALUE && !diary.full()) {
            diary.write(who);
        }

        diary.handOver(who, to, diary.pages.isEmpty() ? EMPTY : GIVES);
        return true;
    }

    /** Умер по-настоящему: дневник падает рядом, как вещи из мешка. */
    public void dropOnDeath(BoryaEntity who) {
        this.dropAll(who, "погиб");
    }

    /** Погиб по-настоящему: дневники остаются на земле. Уходя навсегда, он уносит их с собой. */
    public void dropAll(BoryaEntity who, String why) {
        for (ItemStack diary : this.takeBooks(who.registryAccess())) {
            who.spawnAtLocation(diary);
        }

        // An unknown item cannot lie on the ground: its entry is gone with his entity, the log is the only trace.
        if (!this.unread.isEmpty()) {
            McFriend.LOGGER.warn("Боря: {} - дневник неизвестного мода на землю не положить: {}", why, this.unread);
        }
    }

    /** Every diary that can be read, signed; the current one and those that waited. The others stay in {@link #unread}. */
    public List<ItemStack> takeBooks(HolderLookup.Provider registries) {
        List<ItemStack> books = new ArrayList<>();
        if (this.has()) {
            books.add(this.signed(registries, null));
            this.clear();
        }

        List<CompoundTag> waiting = List.copyOf(this.unread);
        this.unread.clear();
        for (CompoundTag diary : waiting) {
            ItemStack saved = StoredItems.read(registries, diary.getCompound("book"));
            if (saved.isEmpty()) {
                this.unread.add(diary);
            } else {
                this.loadCurrent(saved, diary);
                books.add(this.signed(registries, null));
                this.clear();
            }
        }

        return books;
    }

    public void save(CompoundTag nbt, HolderLookup.Provider registries) {
        List<CompoundTag> diaries = new ArrayList<>();
        if (this.has()) {
            diaries.add(this.saveCurrent(registries));
        }

        for (CompoundTag diary : this.unread) {
            diaries.add(diary.copy());
        }

        if (diaries.isEmpty()) {
            return;
        }

        nbt.put(KEY, diaries.get(0));
        if (diaries.size() > 1) {
            ListTag others = new ListTag();
            others.addAll(diaries.subList(1, diaries.size()));
            nbt.put(KEY_UNREAD, others);
        }
    }

    private CompoundTag saveCurrent(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("book", this.book.save(registries));
        tag.put("pages", this.pages.copy());
        tag.putLong("day", this.day);
        CompoundTag counts = new CompoundTag();
        this.today.forEach(counts::putInt);
        tag.put("today", counts);
        tag.putString("lastMob", this.lastMob);
        return tag;
    }

    public void load(CompoundTag nbt, HolderLookup.Provider registries) {
        this.clear();
        this.unread.clear();
        List<CompoundTag> diaries = new ArrayList<>();
        if (nbt.contains(KEY, Tag.TAG_COMPOUND)) {
            diaries.add(nbt.getCompound(KEY));
        }

        ListTag others = nbt.getList(KEY_UNREAD, Tag.TAG_COMPOUND);
        for (int i = 0; i < others.size(); i++) {
            diaries.add(others.getCompound(i));
        }

        // He keeps one diary at a time: the first readable one, the rest stay as they were saved.
        for (CompoundTag diary : diaries) {
            CompoundTag stored = diary.getCompound("book");
            ItemStack saved = this.has() ? ItemStack.EMPTY : StoredItems.read(registries, stored);
            if (!saved.isEmpty()) {
                this.loadCurrent(saved, diary);
            } else if (StoredItems.holdsItem(stored)) {
                this.unread.add(diary.copy());
            }
        }
    }

    private void loadCurrent(ItemStack saved, CompoundTag tag) {
        this.book = saved;
        this.pages.addAll(tag.getList("pages", Tag.TAG_STRING));
        this.day = tag.contains("day", Tag.TAG_LONG) ? tag.getLong("day") : Long.MIN_VALUE;
        CompoundTag counts = tag.getCompound("today");
        for (String event : counts.getAllKeys()) {
            this.today.put(event, counts.getInt(event));
        }

        this.lastMob = tag.getString("lastMob");
    }
}
