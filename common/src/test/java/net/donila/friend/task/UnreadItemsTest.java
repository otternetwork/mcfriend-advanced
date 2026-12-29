package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.GameBootstrap;
import net.donila.friend.diary.DiaryBook;
import net.donila.friend.item.StoredItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Saved items of a removed mod outside the bag: kept as they were, and items again when the mod is back. */
class UnreadItemsTest {
    private static final UUID ALEX = new UUID(1L, 2L);
    private static final String REMOVED = "removedmod:gadget";
    private static final String DIARY = "mcfriendDiaryBook";

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static CompoundTag removedModItem(int count) {
        CompoundTag stored = ItemSaves.save(new ItemStack(Items.DIAMOND, count));
        stored.putString("id", REMOVED);
        return stored;
    }

    private static ListTag savedGifts(Tools tools) {
        CompoundTag tag = new CompoundTag();
        tools.saved(tag);
        return tag.getCompound("Инструменты").getList("Некуда", Tag.TAG_COMPOUND);
    }

    private static Tools toolsWith(ListTag gifts) {
        CompoundTag inner = new CompoundTag();
        inner.put("Некуда", gifts);
        CompoundTag tag = new CompoundTag();
        tag.put("Инструменты", inner);
        Tools tools = new Tools();
        tools.readIt(tag);
        ItemSaves.unpack(tools);
        return tools;
    }

    private static Map<?, ?> heldGifts(Tools tools) throws ReflectiveOperationException {
        Field field = Tools.class.getDeclaredField("temporaryGifts");
        field.setAccessible(true);
        return (Map<?, ?>)field.get(tools);
    }

    private static CompoundTag gift(CompoundTag item) {
        CompoundTag entry = new CompoundTag();
        entry.putUUID("Даритель", ALEX);
        entry.put("Предмет", item);
        return entry;
    }

    @SuppressWarnings("unchecked")
    private static Rescue.Kept keptForAlex(Rescue rescue) throws ReflectiveOperationException {
        Field field = Rescue.class.getDeclaredField("kept");
        field.setAccessible(true);
        return ((Map<UUID, Rescue.Kept>)field.get(rescue)).get(ALEX);
    }

    private static ListTag savedThings(CompoundTag saved) {
        return saved.getCompound(Rescue.SAVED).getList("Kept", Tag.TAG_COMPOUND).getCompound(0)
            .getList("Things", Tag.TAG_COMPOUND);
    }

    /** What Borya keeps for Alex: 12 bread and an item whose mod is then removed. */
    private static CompoundTag rescueSave() {
        Rescue rescue = new Rescue();
        rescue.keep(ALEX, "Alex", List.of(new ItemStack(Items.BREAD, 12), new ItemStack(Items.DIAMOND, 3)));
        CompoundTag saved = ItemSaves.save(rescue);
        savedThings(saved).getCompound(1).putString("id", REMOVED);
        return saved;
    }

    private static CompoundTag diary(CompoundTag book, long day) {
        CompoundTag diary = new CompoundTag();
        diary.put("book", book);
        diary.putLong("day", day);
        return diary;
    }

    @Test
    void entriesWithoutAnItemAreNotKept() {
        assertTrue(StoredItems.holdsItem(removedModItem(3)));
        assertFalse(StoredItems.holdsItem(new CompoundTag()));
        CompoundTag air = new CompoundTag();
        air.putString("id", "minecraft:air");
        assertFalse(StoredItems.holdsItem(air));
        CompoundTag none = new CompoundTag();
        none.putString("id", REMOVED);
        none.putByte("Count", (byte)0);
        assertFalse(StoredItems.holdsItem(none));
    }

    @Test
    void aToolToGiveBackKeepsItsGiver() throws ReflectiveOperationException {
        ListTag gifts = new ListTag();
        gifts.add(gift(removedModItem(1)));
        gifts.add(gift(ItemSaves.save(new ItemStack(Items.IRON_PICKAXE))));
        Tools tools = toolsWith(gifts);
        assertEquals(1, heldGifts(tools).size());
        assertEquals(gifts, savedGifts(tools));

        ItemSaves.unpack(tools);
        assertEquals(gifts, savedGifts(tools));

        ListTag modIsBack = savedGifts(tools);
        modIsBack.getCompound(0).getCompound("Предмет").putString("id", "minecraft:iron_axe");
        Tools later = toolsWith(modIsBack);
        assertEquals(2, heldGifts(later).size());
        assertTrue(heldGifts(later).values().stream().allMatch(ALEX::equals));
        assertEquals(2, savedGifts(later).size());
    }

    @Test
    void loadingAnotherSaveForgetsTheToolsOfTheFirst() {
        ListTag gifts = new ListTag();
        gifts.add(gift(removedModItem(1)));
        Tools tools = toolsWith(gifts);
        tools.readIt(new CompoundTag());
        ItemSaves.unpack(tools);
        assertTrue(savedGifts(tools).isEmpty());
    }

    @Test
    void aThingOfTheDeadIsWrittenBackForItsOwner() throws ReflectiveOperationException {
        CompoundTag saved = rescueSave();
        Rescue rescue = new Rescue();
        ItemSaves.load(rescue, saved.copy());
        assertEquals(1, keptForAlex(rescue).things.size());
        assertEquals(1, keptForAlex(rescue).unread.size());
        assertEquals(saved, ItemSaves.save(rescue));

        savedThings(saved).getCompound(1).putString("id", "minecraft:emerald");
        Rescue later = new Rescue();
        ItemSaves.load(later, saved);
        assertEquals(2, keptForAlex(later).things.size());
        assertTrue(keptForAlex(later).unread.isEmpty());
    }

    @Test
    void whenAllIsGivenOnlyTheUnreadThingsStay() throws ReflectiveOperationException {
        Rescue rescue = new Rescue();
        ItemSaves.load(rescue, rescueSave());
        rescue.forgetGiven();
        assertEquals(15, keptForAlex(rescue).dropped);

        keptForAlex(rescue).things.clear();
        rescue.forgetGiven();
        assertEquals(1, keptForAlex(rescue).unread.size());
        assertEquals(0, keptForAlex(rescue).dropped);
        assertEquals(0, keptForAlex(rescue).gathered);
        assertEquals(1, savedThings(ItemSaves.save(rescue)).size());

        keptForAlex(rescue).unread.clear();
        rescue.forgetGiven();
        assertTrue(keptForAlex(rescue) == null);
    }

    @Test
    void aDiaryWithAnUnreadableBookIsWrittenBackWhole() {
        CompoundTag saved = new CompoundTag();
        saved.put(DIARY, diary(removedModItem(1), 7L));
        DiaryBook diaryBook = new DiaryBook();
        ItemSaves.load(diaryBook, saved.copy());
        assertFalse(diaryBook.has());
        assertEquals(saved, ItemSaves.save(diaryBook));
    }

    @Test
    void anUnreadableDiaryWaitsBesideANewOne() {
        CompoundTag saved = new CompoundTag();
        saved.put(DIARY, diary(removedModItem(1), 7L));
        ListTag others = new ListTag();
        others.add(diary(ItemSaves.save(new ItemStack(Items.WRITABLE_BOOK)), 9L));
        saved.put(DIARY + "Unread", others);

        DiaryBook diaryBook = new DiaryBook();
        ItemSaves.load(diaryBook, saved);
        assertTrue(diaryBook.has());
        CompoundTag again = ItemSaves.save(diaryBook);
        assertEquals(9L, again.getCompound(DIARY).getLong("day"));
        ListTag waiting = again.getList(DIARY + "Unread", Tag.TAG_COMPOUND);
        assertEquals(1, waiting.size());
        assertEquals(7L, waiting.getCompound(0).getLong("day"));
    }

    @Test
    void everyReadableDiaryIsTakenOutAndTheOthersStay() {
        CompoundTag saved = new CompoundTag();
        saved.put(DIARY, diary(ItemSaves.save(new ItemStack(Items.WRITABLE_BOOK)), 9L));
        ListTag others = new ListTag();
        others.add(diary(ItemSaves.save(new ItemStack(Items.WRITABLE_BOOK)), 8L));
        others.add(diary(removedModItem(1), 7L));
        saved.put(DIARY + "Unread", others);

        DiaryBook diaryBook = new DiaryBook();
        ItemSaves.load(diaryBook, saved);
        List<ItemStack> books = ItemSaves.takeBooks(diaryBook);
        assertEquals(2, books.size());
        assertTrue(books.stream().allMatch(book -> book.is(Items.WRITABLE_BOOK)));
        assertFalse(diaryBook.has());
        CompoundTag left = ItemSaves.save(diaryBook);
        assertEquals(7L, left.getCompound(DIARY).getLong("day"));
        assertFalse(left.contains(DIARY + "Unread"));
        assertTrue(ItemSaves.takeBooks(diaryBook).isEmpty());
    }
}
