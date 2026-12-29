package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import net.donila.friend.GameBootstrap;
import net.donila.friend.StoredFiles;
import net.donila.friend.diary.Diary;
import net.donila.friend.diary.DiaryBook;
import net.donila.friend.home.HomeMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.SnbtPrinterTagVisitor;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What Borya remembers is saved under the same keys and in the same form as in the stored files, so worlds of earlier
 * builds load. Values differ from each other and from the defaults: a lost or swapped key changes the text.
 */
class SaveFilesTest {
    private static final UUID ALEX = new UUID(12L, 34L);
    private static final UUID SAM = new UUID(56L, 78L);
    private static final BlockPos CENTER = new BlockPos(-1200, -40, 3456);
    private static final BlockPos FURNACE = new BlockPos(17, 70, -90);

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** NBT as text with sorted keys, one per line. */
    private static String text(CompoundTag tag) {
        return new SnbtPrinterTagVisitor().visit(tag) + "\n";
    }

    private static void assertSame(CompoundTag expected, CompoundTag actual) {
        assertEquals(text(expected), text(actual));
    }

    private static void checkStored(String name, CompoundTag saved) throws IOException {
        StoredFiles.check("saves/" + name + ".txt", text(saved));
    }

    // ---- home ----

    private static CompoundTag home(double x, String tier, long since) {
        CompoundTag home = new CompoundTag();
        home.putDouble("x", x);
        home.putDouble("z", x + 0.25);
        home.putInt("низ", 61);
        home.putInt("верх", 75);
        home.put("углыX", new IntArrayTag(corners(1.5F, 9.5F, 5.25F)));
        home.put("углыZ", new IntArrayTag(corners(-2.5F, -3.5F, 8.75F)));
        home.putString("ступень", tier);
        home.putDouble("вероятность", 0.875);
        home.putBoolean("ночует", true);
        home.putLong("с", since);
        return home;
    }

    private static int[] corners(float... values) {
        int[] bits = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            bits[i] = Float.floatToIntBits(values[i]);
        }

        return bits;
    }

    private static CompoundTag oldHome(double x, double z, long since) {
        CompoundTag old = new CompoundTag();
        old.putDouble("x", x);
        old.putDouble("z", z);
        old.putLong("с", since);
        return old;
    }

    /** HomeMemory gets a home only by looking at a world, so its sample is written by hand. */
    private static CompoundTag homeSave() {
        CompoundTag saved = new CompoundTag();
        saved.putInt("ДомНочей", 2);
        saved.putDouble("ДомДругойX", 301.5);
        saved.putDouble("ДомДругойZ", -302.5);
        saved.putLong("ДомДень", 14L);
        saved.putBoolean("ДомРучной", true);
        saved.putDouble("ДомСпросилX", 401.5);
        saved.putDouble("ДомСпросилZ", -402.5);
        CompoundTag owned = home(100.5, "ДОМ", 24000L);
        owned.putUUID("чей", ALEX);
        saved.put("Дом", owned);
        saved.put("Времянка", home(900.5, "ВРЕМЯНКА", 48000L));
        ListTag old = new ListTag();
        old.add(oldHome(-501.5, 502.5, 1000L));
        old.add(oldHome(601.5, -602.5, 2000L));
        saved.put("СтарыеДома", old);
        return saved;
    }

    private static CompoundTag homeAgain(CompoundTag saved) {
        HomeMemory memory = new HomeMemory();
        memory.load(saved.copy());
        CompoundTag again = new CompoundTag();
        memory.save(again);
        return again;
    }

    @Test
    void homeMemory() throws IOException {
        CompoundTag saved = homeAgain(homeSave());
        assertSame(homeSave(), saved);
        assertSame(saved, homeAgain(saved));
        checkStored("home", saved);
    }

    // ---- orders ----

    private static CompoundTag saveOrders(CraftOrder craft, MineOrder mine, OrderQueue queue) {
        CompoundTag saved = new CompoundTag();
        craft.save(saved);
        mine.save(saved);
        queue.save(saved);
        return saved;
    }

    private static CompoundTag ordersAgain(CompoundTag saved) {
        CraftOrder craft = new CraftOrder();
        MineOrder mine = new MineOrder();
        OrderQueue queue = new OrderQueue();
        craft.load(saved.copy());
        mine.load(saved.copy());
        queue.load(saved.copy());
        return saveOrders(craft, mine, queue);
    }

    @Test
    void ordersAndQueue() throws IOException {
        CraftOrder craft = new CraftOrder();
        assertTrue(craft.start(ALEX, "Alex", Items.IRON_PICKAXE, 9));
        craft.made(5);
        craft.delivered(3);
        craft.putAway(2);
        craft.waitFor(Items.IRON_INGOT, 7);
        craft.furnace(FURNACE, Items.GLASS, 6, 4);
        craft.sub(CraftOrder.SUB_MINE);
        MineOrder mine = new MineOrder();
        assertTrue(mine.startForCraft(SAM, CENTER, Blocks.COBBLESTONE, 64));
        assertFalse(mine.mined(10));
        mine.waitingTool(true);
        OrderQueue queue = new OrderQueue();
        assertTrue(queue.add(OrderQueue.CRAFT, Items.STICK, 8, ALEX, "Alex", CENTER));
        assertTrue(queue.add(OrderQueue.MINE, Items.COBBLESTONE, 32, SAM, "Sam", FURNACE));

        CompoundTag saved = saveOrders(craft, mine, queue);
        assertSame(saved, ordersAgain(saved));
        checkStored("orders", saved);
    }

    /** The mine order above has both flags on; here only one, so swapped flags show. */
    @Test
    void mineOrderNotWaitingForATool() throws IOException {
        MineOrder mine = new MineOrder();
        assertTrue(mine.startForCraft(ALEX, FURNACE, Blocks.COBBLED_DEEPSLATE, 48));
        assertFalse(mine.mined(20));
        mine.waitingTool(false);

        CompoundTag saved = saveOrders(new CraftOrder(), mine, new OrderQueue());
        assertSame(saved, ordersAgain(saved));
        checkStored("mine_order", saved);
    }

    // ---- diary ----

    @Test
    void diaryOfTheDay() throws IOException {
        Diary diary = new Diary();
        diary.situation(() -> new Diary.Situation("дом", "вечер"));
        assertTrue(diary.rememberWildlife("minecraft:fox"));
        assertTrue(diary.rememberWildlife("minecraft:cow"));
        // Trifles become an entry after 600 ticks of them.
        for (int tick = 0; tick < 600; tick++) {
            diary.trifles2(1000L + tick, "гулял", "лес", "прогулка");
        }
        diary.write(2000L, "взрыв", "крипер", "minecraft:gunpowder", 3, "бой", "подошёл близко", "Alex");
        diary.write(3000L, "сон", null, null, null);

        CompoundTag saved = new CompoundTag();
        diary.save(saved);
        assertEquals(3, diary.all(3000L).size());

        Diary loaded = new Diary();
        loaded.load(saved.copy(), 4000L);
        CompoundTag again = new CompoundTag();
        loaded.save(again);
        assertSame(saved, again);
        checkStored("diary", saved);
    }

    private static CompoundTag diaryBook(CompoundTag book, long day, String lastMob) {
        CompoundTag diary = new CompoundTag();
        diary.put("book", book);
        ListTag pages = new ListTag();
        pages.add(StringTag.valueOf("{\"text\":\"Первый день\"}"));
        pages.add(StringTag.valueOf("{\"text\":\"Второй день\"}"));
        diary.put("pages", pages);
        diary.putLong("day", day);
        CompoundTag today = new CompoundTag();
        today.putInt("алмазы", 4);
        today.putInt("мобы", 5);
        diary.put("today", today);
        diary.putString("lastMob", lastMob);
        return diary;
    }

    private static CompoundTag bookAgain(CompoundTag saved) {
        DiaryBook book = new DiaryBook();
        ItemSaves.load(book, saved.copy());
        assertTrue(book.has());
        return ItemSaves.save(book);
    }

    /** Pages are written only by a Borya in a world, so the sample is written by hand; the second book is of a removed mod. */
    @Test
    void diaryBook() throws IOException {
        CompoundTag sample = new CompoundTag();
        sample.put("mcfriendDiaryBook", diaryBook(ItemSaves.save(new ItemStack(Items.WRITABLE_BOOK)), 7L, "minecraft:zombie"));
        CompoundTag removed = ItemSaves.save(new ItemStack(Items.WRITABLE_BOOK));
        removed.putString("id", "removedmod:book");
        ListTag unread = new ListTag();
        unread.add(diaryBook(removed, 6L, "minecraft:spider"));
        sample.put("mcfriendDiaryBookUnread", unread);

        CompoundTag saved = bookAgain(sample);
        assertSame(sample, saved);
        assertSame(saved, bookAgain(saved));
        checkStored("diary_book", saved);
    }

    // ---- kept items ----

    private static CompoundTag rescueAgain(CompoundTag saved) {
        Rescue rescue = new Rescue();
        ItemSaves.load(rescue, saved.copy());
        return ItemSaves.save(rescue);
    }

    @Test
    void thingsOfTheDead() throws IOException {
        Rescue rescue = new Rescue();
        ItemStack wornPickaxe = new ItemStack(Items.IRON_PICKAXE);
        wornPickaxe.setDamageValue(17);
        rescue.keep(ALEX, "Alex", List.of(new ItemStack(Items.BREAD, 12), wornPickaxe));
        rescue.keep(SAM, "Sam", List.of(new ItemStack(Items.DIAMOND, 3)));
        CompoundTag sample = ItemSaves.save(rescue);
        // Some things were lost: more dropped than gathered.
        ListTag owners = sample.getCompound(Rescue.SAVED).getList("Kept", Tag.TAG_COMPOUND);
        owners.getCompound(0).putInt("Dropped", 20);
        owners.getCompound(1).putInt("Dropped", 8);
        // Things still on the ground come only from a death in a world.
        CompoundTag lying = new CompoundTag();
        lying.putUUID("Item", new UUID(90L, 91L));
        lying.putUUID("Whose", ALEX);
        lying.putLong("Until", 5900L);
        ListTag ground = new ListTag();
        ground.add(lying);
        sample.getCompound(Rescue.SAVED).put("Lying", ground);

        CompoundTag saved = rescueAgain(sample);
        assertSame(sample, saved);
        assertSame(saved, rescueAgain(saved));
        checkStored("things_of_the_dead", saved);
    }

    private static CompoundTag gift(UUID giver, CompoundTag item) {
        CompoundTag gift = new CompoundTag();
        gift.putUUID("Даритель", giver);
        gift.put("Предмет", item);
        return gift;
    }

    private static CompoundTag toolsAgain(CompoundTag saved) {
        Tools tools = new Tools();
        tools.readIt(saved.copy());
        ItemSaves.unpack(tools);
        CompoundTag again = new CompoundTag();
        tools.saved(again);
        return again;
    }

    /** One readable tool only: Tools keeps them in a map without a fixed order. Unread ones are saved before it. */
    @Test
    void toolsToGiveBack() throws IOException {
        CompoundTag removed = ItemSaves.save(new ItemStack(Items.IRON_AXE));
        removed.putString("id", "removedmod:axe");
        ListTag gifts = new ListTag();
        gifts.add(gift(SAM, removed));
        gifts.add(gift(ALEX, ItemSaves.save(new ItemStack(Items.IRON_PICKAXE))));
        CompoundTag phrases = new CompoundTag();
        phrases.putLong("pickaxe", 1000L);
        phrases.putLong("rod", 2000L);
        CompoundTag inner = new CompoundTag();
        inner.put("Фраза", phrases);
        inner.put("Некуда", gifts);
        CompoundTag sample = new CompoundTag();
        sample.put("Инструменты", inner);

        CompoundTag saved = toolsAgain(sample);
        assertSame(sample, saved);
        assertSame(saved, toolsAgain(saved));
        checkStored("tools_to_give_back", saved);
    }
}
