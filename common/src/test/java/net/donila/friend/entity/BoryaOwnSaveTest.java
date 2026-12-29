package net.donila.friend.entity;

import static net.donila.friend.SavedTags.assertSame;
import static net.donila.friend.SavedTags.checkFlags;
import static net.donila.friend.SavedTags.checkRoundTrip;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.GameBootstrap;
import net.donila.friend.WithoutConstructor;
import net.donila.friend.meter.Meters;
import net.donila.friend.talk.Bubble;
import net.donila.friend.task.ItemSaves;
import net.donila.friend.task.Tasks;
import net.donila.friend.wood.Request;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * BoryaEntity.saveOwn and loadOwn: everything the mod itself saves with Borya, without what the game and WalkerEntity
 * add. He is made without his constructor, which needs a running server; the fields these two methods use are filled in
 * here. OwnEntityData is the part that differs between the game versions.
 */
class BoryaOwnSaveTest {
    /** Game time at loading; later times in a save are cut to it. */
    private static final long NOW = 100000L;
    private static final UUID ALEX = new UUID(12L, 34L);
    private static final UUID SAM = new UUID(56L, 78L);
    private static final long HERE = cell(-1200, -40, 3456);
    private static final long THERE = cell(17, 70, -90);

    /** Fields of BoryaEntity that save themselves and are made without arguments. */
    private static final List<String> PARTS = List.of(
        "said", "met", "modThings", "tired", "growth", "playerHits", "gear", "underGround", "pickaxe", "building22",
        "otherWorld", "inventory", "stockBlock", "stockTree", "stockIron", "grove", "notes", "home", "bed", "eventHome",
        "mine", "parting", "longRun", "flowers", "hunger", "fish", "ownMine", "diary", "diaryBook", "craftOrder",
        "orderQueue", "life", "mineOrder", "homeRepair", "building2"
    );

    /** His health is in entity data; loading only compares it with the maximum. */
    private static final class HealthyBorya extends BoryaEntity {
        private HealthyBorya() {
            super(null, null);
        }

        @Override
        public float getHealth() {
            return 20.0F;
        }
    }

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static long cell(int x, int y, int z) {
        return new BlockPos(x, y, z).asLong();
    }

    private static void fill(BoryaEntity borya, String name, Object value) throws ReflectiveOperationException {
        WithoutConstructor.set(BoryaEntity.class, name, borya, value);
    }

    /** The key of the synced speech bubble. */
    @SuppressWarnings("unchecked")
    static EntityDataAccessor<CompoundTag> says() throws ReflectiveOperationException {
        Field says = BoryaEntity.class.getDeclaredField("SAYS");
        says.setAccessible(true);
        return (EntityDataAccessor<CompoundTag>)says.get(null);
    }

    private static BoryaEntity borya() throws ReflectiveOperationException {
        BoryaEntity borya = WithoutConstructor.make(HealthyBorya.class);
        WithoutConstructor.set(Entity.class, "level", borya, WithoutConstructor.level(NOW));
        WithoutConstructor.set(
            LivingEntity.class, "attributes", borya,
            new AttributeMap(AttributeSupplier.builder().add(Attributes.MAX_HEALTH, 20.0).build())
        );
        WithoutConstructor.set(Mob.class, "handItems", borya, NonNullList.withSize(2, ItemStack.EMPTY));
        WithoutConstructor.set(Mob.class, "handDropChances", borya, new float[]{0.085F, 0.085F});
        OwnEntityData.fill(borya);
        for (String name : PARTS) {
            Field part = BoryaEntity.class.getDeclaredField(name);
            fill(borya, name, part.getType().getDeclaredConstructor().newInstance());
        }

        // No tasks to choose from, so none is running.
        Constructor<Tasks> tasks = Tasks.class.getDeclaredConstructor(List.class);
        tasks.setAccessible(true);
        fill(borya, "tasks", tasks.newInstance(List.of()));
        fill(borya, "bubble", new Bubble(borya, says()));
        fill(borya, "meters", Meters.forBorya(0.5, 0.2, 0.1));
        fill(borya, "burrowPlaced", new LinkedHashMap<>());
        // The names are the ones the constructor gives: only known switches are loaded.
        Map<String, Boolean> switches = new LinkedHashMap<>();
        switches.put("ходить за мной", false);
        switches.put("брать из моих сундуков", false);
        switches.put("говорить через ЛЛМ", false);
        fill(borya, "switches", switches);
        return borya;
    }

    private static CompoundTag again(CompoundTag saved) throws ReflectiveOperationException {
        BoryaEntity borya = borya();
        borya.loadOwn(saved);
        CompoundTag again = new CompoundTag();
        borya.saveOwn(again);
        return again;
    }

    /** The compound of one part inside the save; made when the part saves nothing by default. */
    private static CompoundTag part(CompoundTag saved, String name) {
        if (!saved.contains(name)) {
            saved.put(name, new CompoundTag());
        }

        return saved.getCompound(name);
    }

    private static ListTag listOf(CompoundTag... tags) {
        ListTag list = new ListTag();
        list.addAll(List.of(tags));
        return list;
    }

    /** One value of every part shows that it is loaded and saved; all their keys are in the tests of the parts. */
    private static void fillParts(CompoundTag sample) {
        sample.putUUID("ButchercraftRecipient", ALEX);
        CompoundTag season = part(part(sample, "McFriendSeasons"), "minecraft:overworld");
        season.putInt("Clock", 1);
        season.putString("Season", "winter");
        season.putString("Tropical", "dry");
        season.putString("Pending", "spring");
        season.putBoolean("Snow", true);
        season.putBoolean("Warning", false);
        CompoundTag phrase = new CompoundTag();
        phrase.putString("text", "Привет");
        sample.put("SpeechHistory", listOf(phrase));
        part(sample, "Цветы").putInt("Сказано", 2);
        sample.putLong("РыбаДо", 3L);
        part(sample, "Показатели").putDouble(Meters.SATIETY, 4.5);
        sample.putDouble("отнялГолод", 0.75);
        part(sample, "Рост").putInt("еда", 5);
        sample.putInt("ПросилМеч", 6);
        sample.putBoolean("БлокиНужда", true);
        sample.putBoolean("ДеревоПросил", true);
        sample.putInt("ЖелезоПросилНужно", 7);
        sample.putBoolean("РощаСажал", true);
        part(sample, "Заметки").putBoolean("первая", true);
        sample.putString("mcfriendWildlife", "minecraft:fox");
        CompoundTag book = ItemSaves.save(new ItemStack(Items.WRITABLE_BOOK));
        book.putString("id", "removedmod:book");
        part(sample, "mcfriendDiaryBook").put("book", book);
        sample.putInt("ДомНочей", 8);
        CompoundTag bed = part(sample, "Кровать");
        bed.putLong("где", HERE);
        bed.putBoolean("назначена", true);
        part(sample, "СобытияДома").putLong("последнее", 9L);
        ListTag onceSaid = new ListTag();
        onceSaid.add(StringTag.valueOf("Пока"));
        part(sample, "Встречи").put("один раз", onceSaid);
        part(sample, "Вещи модов").putString("прошлая", "thing_globe");
        part(sample, "Молчание").putLong("minecraft:cow", 10L);
        part(sample, "Gifts").putString("Reason", "подарок");
        sample.put("Дрова", new Request(SAM, BlockPos.of(THERE)).save());
        part(sample, "Инвентарь").putBoolean("Предупредил", true);
        sample.putBoolean("ШахтаПросится", true);
        part(sample, "СвояШахта").putBoolean("button", true);
        sample.putLong("РазлукаВрозь", 11L);
        sample.putLong("ДолгийБег", 12L);
        part(sample, "ШахтаТемнота").putLong("пещера", 13L);
        sample.putLong("КиркаПроснулся", 14L);
        part(sample, "mcfriend_постройки").putBoolean("жеодуВидел", true);
        part(sample, "mcfriend_другой_мир").putBoolean("тыВернулся", true);
        sample.putLong("ГолодПросилВ", 15L);
        sample.putLongArray("Постройка", new long[]{HERE, THERE});
        fillOrders(sample);
        fillRepair(part(sample, "HomeRepair"));
    }

    private static void fillOrders(CompoundTag sample) {
        CompoundTag craft = part(sample, "CraftOrder");
        craft.putString("Item", "minecraft:stick");
        craft.putInt("Count", 16);
        craft.putInt("Made", 0);
        craft.putInt("Delivered", 0);
        craft.putInt("PutAway", 0);
        craft.putUUID("AskedBy", ALEX);
        craft.putString("AskedName", "Alex");
        craft.putString("State", "work");
        CompoundTag mine = part(sample, "MineOrder");
        mine.putString("block", "minecraft:cobblestone");
        mine.putInt("want", 18);
        mine.putInt("mined", 17);
        mine.putUUID("asker", SAM);
        mine.putLong("center", HERE);
        mine.putBoolean("waitingTool", false);
        CompoundTag queued = new CompoundTag();
        queued.putString("Kind", "craft");
        queued.putString("Item", "minecraft:torch");
        queued.putInt("Count", 19);
        queued.putUUID("AskedBy", SAM);
        queued.putString("AskedName", "Sam");
        queued.putLong("Center", THERE);
        sample.put("OrderQueue", listOf(queued));
    }

    private static CompoundTag block(String name) {
        CompoundTag state = new CompoundTag();
        state.putString("Name", name);
        return state;
    }

    private static void fillRepair(CompoundTag repair) {
        CompoundTag cell = new CompoundTag();
        cell.putLong("P", HERE);
        cell.put("S", block("minecraft:oak_planks"));
        cell.putBoolean("D", false);
        repair.putBoolean("Offered", true);
        repair.putBoolean("Accepted", false);
        repair.putBoolean("Paused", false);
        repair.putBoolean("Ci", false);
        repair.putLong("ReviewUntil", 20L);
        repair.putLong("PendingUntil", 21L);
        repair.putInt("Spent", 22);
        repair.putIntArray("Bounds", new int[]{-1, -2, -3, 1, 2, 3});
        repair.put("Crater", new ListTag());
        repair.put("Structure", listOf(cell));
    }

    private static final String[] OWN_FLAGS = {
        "Обморок", "Погиб", "НайдиЕдыЗаМной", "ПроводыОтказ", "ПроводыБросили", "РазбудилиДоУтра", "РазбудилиБезСил",
        "ОбидаЗаСтену", "НораСтоя", "УДома", "ДомойПоКнопке", "ДомойРазошлись", "Поздороваться", "БылРядом",
        "ЗаМнойДалеко", "ПешкомПослеСмерти", "ПринялИзвинение", "Выключатели/ходить за мной",
        "Выключатели/брать из моих сундуков", "Выключатели/говорить через ЛЛМ"
    };

    private static CompoundTag burrowBlock(long where, String world, String block) {
        CompoundTag placed = new CompoundTag();
        placed.putLong("Где", where);
        placed.putString("Мир", world);
        placed.put("Блок", block(block));
        return placed;
    }

    /** Values that BoryaEntity keeps in fields of its own. */
    private static void fillOwn(CompoundTag sample) {
        for (String flag : OWN_FLAGS) {
            String[] names = flag.split("/");
            CompoundTag owner = names.length == 1 ? sample : part(sample, names[0]);
            owner.putBoolean(names[names.length - 1], true);
        }

        sample.putUUID("НайдиЕды", new UUID(1L, 2L));
        sample.putLong("НайдиЕдыС", 31L);
        sample.putInt("Проводы", BoryaEntity.SeeOff.CONDUCT.ordinal());
        sample.putLong("Замуровал", cell(1, 2, 3));
        sample.putUUID("ЗамуровалКто", new UUID(3L, 4L));
        sample.putLong("ЗаМнойМесто", cell(4, 5, 6));
        sample.putLong("ЗаМнойС", 32L);
        sample.putLong("РазбудилиВ", 33L);
        sample.putLong("ОбиделсяДо", 34L);
        sample.putInt("УдаровВоСне", 35);
        sample.putLong("УдарыВоСнеС", 36L);
        sample.putLongArray("НораОткрыть", new long[]{cell(7, 8, 9), cell(8, 8, 9)});
        sample.put("НораСвои", listOf(
            burrowBlock(cell(7, 8, 9), "minecraft:overworld", "minecraft:dirt"),
            burrowBlock(cell(8, 8, 9), "minecraft:the_nether", "minecraft:netherrack")
        ));
        sample.putLongArray("НораВход", new long[]{cell(9, 8, 9), cell(10, 8, 9)});
        sample.putInt("ТвоихСмертей", 37);
        CompoundTag refusal = new CompoundTag();
        refusal.putUUID("Player", new UUID(5L, 6L));
        refusal.putLong("Until", NOW + 38L);
        sample.put("PlayerHitRefusals", listOf(refusal));
        sample.putUUID("ПозвалЗаСобой", new UUID(7L, 8L));
        sample.putUUID("ДуетсяНа", new UUID(9L, 10L));
        sample.putLong("ДуетсяДо", 39L);
        sample.putString("ДроваОтказ", "руками");
    }

    private static CompoundTag sample() throws ReflectiveOperationException {
        // What a save without any keys becomes; the values below replace a part of it.
        CompoundTag sample = again(new CompoundTag());
        fillParts(sample);
        fillOwn(sample);
        return sample;
    }

    /** The whole save at once, so two parts writing the same key show too. */
    @Test
    void ownSave() throws Exception {
        CompoundTag sample = sample();
        checkRoundTrip("borya_own", sample, BoryaOwnSaveTest::again);
        checkFlags(sample, BoryaOwnSaveTest::again, OWN_FLAGS);
    }

    @Test
    void clientsSeeWhetherHePerishedAfterLoading() throws ReflectiveOperationException {
        BoryaEntity borya = borya();
        CompoundTag saved = new CompoundTag();
        saved.putBoolean("Погиб", true);
        borya.loadOwn(saved);
        assertTrue(OwnEntityData.clientsSeeHimPerished(borya));
        saved.putBoolean("Погиб", false);
        borya.loadOwn(saved);
        assertFalse(OwnEntityData.clientsSeeHimPerished(borya));
    }

    /** Saves from before the list of his own burrow blocks have no such key, and it stays away. */
    @Test
    void burrowOfOldBuilds() throws ReflectiveOperationException {
        CompoundTag old = sample();
        old.remove("НораСвои");
        CompoundTag saved = again(old.copy());
        assertFalse(saved.contains("НораСвои"));
        assertSame(old, saved);
    }
}
