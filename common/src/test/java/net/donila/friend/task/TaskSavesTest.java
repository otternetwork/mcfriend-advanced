package net.donila.friend.task;

import static net.donila.friend.SavedTags.checkFlags;
import static net.donila.friend.SavedTags.checkRoundTrip;
import static net.donila.friend.SavedTags.checkStored;
import static net.donila.friend.SavedTags.sorted;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import net.donila.friend.GameBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What Borya's tasks save. The samples are written by hand: most of this data comes only from looking at a world. */
class TaskSavesTest {
    /** Game time at loading; later times in a save are cut to it. */
    private static final long NOW = 100000L;
    private static final UUID ALEX = new UUID(12L, 34L);
    private static final UUID SAM = new UUID(56L, 78L);
    private static final long HERE = cell(-1200, -40, 3456);
    private static final long THERE = cell(17, 70, -90);
    private static final long FAR = cell(5, 6, 7);

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static long cell(int x, int y, int z) {
        return new BlockPos(x, y, z).asLong();
    }

    private static CompoundTag in(String key, CompoundTag inner) {
        CompoundTag tag = new CompoundTag();
        tag.put(key, inner);
        return tag;
    }

    private static int[] numbers(int first, int count) {
        return IntStream.range(first, first + count).toArray();
    }

    private static CompoundTag items(String id, int count) {
        CompoundTag items = new CompoundTag();
        items.putString("id", id);
        items.putInt("n", count);
        return items;
    }

    // ---- home repair ----

    private static CompoundTag blockState(String name) {
        CompoundTag state = new CompoundTag();
        state.putString("Name", name);
        return state;
    }

    private static CompoundTag repairCell(long where, CompoundTag state, boolean done) {
        CompoundTag cell = new CompoundTag();
        cell.putLong("P", where);
        cell.put("S", state);
        cell.putBoolean("D", done);
        return cell;
    }

    private static CompoundTag repairAgain(CompoundTag saved) {
        HomeRepair repair = new HomeRepair();
        repair.load(saved);
        CompoundTag again = new CompoundTag();
        repair.save(again);
        return again;
    }

    /** Accepted and paused exclude each other, so the sample has only one of them. */
    @Test
    void homeRepair() throws Exception {
        CompoundTag stairs = blockState("minecraft:oak_stairs");
        CompoundTag properties = new CompoundTag();
        properties.putString("facing", "west");
        properties.putString("half", "top");
        stairs.put("Properties", properties);
        ListTag crater = new ListTag();
        crater.add(repairCell(HERE, blockState("minecraft:dirt"), false));
        crater.add(repairCell(THERE, blockState("minecraft:stone"), true));
        ListTag structure = new ListTag();
        structure.add(repairCell(FAR, stairs, false));
        CompoundTag repair = new CompoundTag();
        repair.putBoolean("Offered", true);
        repair.putBoolean("Accepted", true);
        repair.putBoolean("Paused", false);
        repair.putBoolean("Ci", true);
        repair.putLong("ReviewUntil", 1000L);
        repair.putLong("PendingUntil", 2000L);
        repair.putInt("Spent", 3);
        repair.putIntArray("Bounds", new int[]{-10, 60, -20, 30, 80, 40});
        repair.putUUID("Who", ALEX);
        repair.put("Crater", crater);
        repair.put("Structure", structure);
        CompoundTag sample = in("HomeRepair", repair);
        checkRoundTrip("home_repair", sample, TaskSavesTest::repairAgain);
        checkFlags(
            sample, TaskSavesTest::repairAgain, "HomeRepair/Offered", "HomeRepair/Accepted", "HomeRepair/Paused",
            "HomeRepair/Ci"
        );
    }

    /** Older builds kept only the block name of a cell. */
    @Test
    void homeRepairOfOldBuilds() throws IOException {
        CompoundTag cell = new CompoundTag();
        cell.putLong("P", HERE);
        cell.putString("B", "minecraft:cobblestone");
        ListTag structure = new ListTag();
        structure.add(cell);
        CompoundTag repair = new CompoundTag();
        repair.putBoolean("Paused", true);
        repair.put("Structure", structure);
        checkStored("home_repair_old_form", repairAgain(in("HomeRepair", repair)));
    }

    // ---- grove, blocks, buildings ----

    private static CompoundTag felledTree(long where, long time, boolean inGrove, int visits, double from) {
        CompoundTag tree = new CompoundTag();
        tree.putLong("Низ", where);
        tree.putLong("Когда", time);
        tree.putBoolean("ВРоще", inGrove);
        tree.putInt("Заходов", visits);
        tree.putDouble("X0", from);
        tree.putDouble("Y0", from + 1.5);
        tree.putDouble("Z0", from + 2.5);
        tree.putDouble("X1", from + 13.5);
        tree.putDouble("Y1", from + 14.5);
        tree.putDouble("Z1", from + 15.5);
        return tree;
    }

    private static CompoundTag groveAgain(CompoundTag saved) {
        Grove grove = new Grove();
        grove.readIt(saved, NOW);
        CompoundTag again = new CompoundTag();
        grove.saved(again);
        return again;
    }

    @Test
    void grove() throws Exception {
        ListTag felled = new ListTag();
        felled.add(felledTree(HERE, 1000L, true, 2, 100.0));
        felled.add(felledTree(THERE, 3000L, false, 4, -200.0));
        CompoundTag sample = new CompoundTag();
        sample.putLong("РощаУгол", FAR);
        sample.putIntArray("РощаВерх", numbers(1, Grove.sides() * Grove.sides()));
        sample.putBoolean("РощаСажал", true);
        sample.putBoolean("РощаДосадить", true);
        sample.put("РощаСрубленные", felled);
        checkRoundTrip("grove", sample, TaskSavesTest::groveAgain);
        checkFlags(sample, TaskSavesTest::groveAgain, "РощаСажал", "РощаДосадить");
    }

    private static CompoundTag blockStockAgain(CompoundTag saved) {
        BlockStock stock = new BlockStock();
        stock.readIt(saved);
        CompoundTag again = new CompoundTag();
        stock.saved(again);
        return again;
    }

    @Test
    void blockStock() throws Exception {
        CompoundTag sample = new CompoundTag();
        sample.putBoolean("БлокиНужда", true);
        sample.putBoolean("БлокиСказалУход", true);
        sample.putBoolean("БлокиПереехало", true);
        sample.putBoolean("БлокиОтпущен", true);
        sample.putLong("БлокиМесто", HERE);
        sample.putIntArray("БлокиВерх", numbers(1, 17 * 17));
        sample.putInt("БлокиРадиус", 6);
        checkRoundTrip("block_stock", sample, TaskSavesTest::blockStockAgain);
        checkFlags(
            sample, TaskSavesTest::blockStockAgain, "БлокиНужда", "БлокиСказалУход", "БлокиПереехало", "БлокиОтпущен"
        );
    }

    private static CompoundTag spawner(long where, String mob) {
        CompoundTag spawner = new CompoundTag();
        spawner.putLong("где", where);
        spawner.putString("чей", mob);
        return spawner;
    }

    @Test
    void buildings() throws Exception {
        ListTag said = new ListTag();
        said.add(StringTag.valueOf("крепость"));
        said.add(StringTag.valueOf("древний город"));
        ListTag spawners = new ListTag();
        spawners.add(spawner(HERE, "minecraft:zombie"));
        spawners.add(spawner(THERE, "minecraft:cave_spider"));
        CompoundTag buildings = new CompoundTag();
        buildings.put("сказано", said);
        buildings.put("спавнеры", spawners);
        buildings.putLongArray("темницы", new long[]{FAR, cell(8, 9, 10)});
        buildings.putBoolean("жеодуВидел", true);
        checkRoundTrip("buildings", sorted(in("mcfriend_постройки", buildings)), saved -> {
            Buildings loaded = new Buildings();
            loaded.load(saved);
            CompoundTag again = new CompoundTag();
            loaded.save(again);
            return sorted(again);
        });
    }

    // ---- flowers, seasons, other worlds ----

    @Test
    void flowers() throws Exception {
        CompoundTag special = new CompoundTag();
        special.putInt("minecraft:poppy", 5);
        special.putInt("minecraft:wither_rose", 6);
        CompoundTag flowers = new CompoundTag();
        flowers.putInt("Сказано", 3);
        flowers.putLong("ФразаВ", 400L);
        flowers.put("Особые", special);
        checkRoundTrip("flowers", in("Цветы", flowers), saved -> {
            Flowers loaded = new Flowers();
            loaded.load(saved);
            CompoundTag again = new CompoundTag();
            loaded.save(again);
            return again;
        });
    }

    private static CompoundTag season(int clock, String season, String tropical, String pending) {
        CompoundTag memory = new CompoundTag();
        memory.putInt("Clock", clock);
        memory.putString("Season", season);
        memory.putString("Tropical", tropical);
        memory.putString("Pending", pending);
        memory.putBoolean("Snow", true);
        memory.putBoolean("Warning", true);
        return memory;
    }

    /** Borya is only the key of a map here, and the map takes null as one. */
    private static CompoundTag seasonsAgain(CompoundTag saved) {
        SeasonalWork.load(null, saved);
        CompoundTag again = new CompoundTag();
        SeasonalWork.save(null, again);
        SeasonalWork.load(null, new CompoundTag());
        return again;
    }

    @Test
    void seasons() throws Exception {
        CompoundTag worlds = new CompoundTag();
        worlds.put("minecraft:overworld", season(1000, "winter", "dry", "spring"));
        worlds.put("othermod:garden", season(2000, "summer", "wet", "autumn"));
        CompoundTag sample = in("McFriendSeasons", worlds);
        checkRoundTrip("seasons", sample, TaskSavesTest::seasonsAgain);
        checkFlags(
            sample, TaskSavesTest::seasonsAgain, "McFriendSeasons/minecraft:overworld/Snow",
            "McFriendSeasons/minecraft:overworld/Warning", "McFriendSeasons/othermod:garden/Snow",
            "McFriendSeasons/othermod:garden/Warning"
        );
    }

    private static CompoundTag otherWorldAgain(CompoundTag saved) {
        OtherWorld otherWorld = new OtherWorld();
        otherWorld.load(saved);
        CompoundTag again = new CompoundTag();
        otherWorld.save(again);
        return sorted(again);
    }

    @Test
    void otherWorld() throws Exception {
        CompoundTag trip = new CompoundTag();
        trip.putBoolean("домойПешком", true);
        trip.putBoolean("тыВернулся", true);
        trip.putBoolean("изАда", true);
        trip.putBoolean("драконПобеждён", true);
        trip.putLong("куда", HERE);
        trip.putLongArray("держу", new long[]{1000L, 2000L});
        trip.putBoolean("походВАд", true);
        trip.putBoolean("походПришёл", true);
        CompoundTag sample = sorted(in("mcfriend_другой_мир", trip));
        checkRoundTrip("other_world", sample, TaskSavesTest::otherWorldAgain);
        checkFlags(
            sample, TaskSavesTest::otherWorldAgain, "mcfriend_другой_мир/домойПешком", "mcfriend_другой_мир/тыВернулся",
            "mcfriend_другой_мир/изАда", "mcfriend_другой_мир/драконПобеждён", "mcfriend_другой_мир/походВАд",
            "mcfriend_другой_мир/походПришёл"
        );
    }

    // ---- gear and life ----

    /** The tools inside have their own test with items: SaveFilesTest. */
    @Test
    void gear() throws Exception {
        CompoundTag phrases = new CompoundTag();
        phrases.putLong("pickaxe", 1000L);
        phrases.putLong("rod", 2000L);
        CompoundTag sample = in("Инструменты", in("Фраза", phrases));
        sample.putInt("ПросилМеч", 3);
        sample.putInt("ПросилБроню", 4);
        checkRoundTrip("gear", sample, saved -> {
            Gear loaded = new Gear();
            loaded.readIt(saved);
            CompoundTag again = new CompoundTag();
            loaded.saved(again);
            return again;
        });
    }

    @Test
    void life() throws Exception {
        Rescue rescue = new Rescue();
        rescue.keep(SAM, "Sam", List.of(new ItemStack(Items.DIAMOND, 3)));
        CompoundTag gifts = new CompoundTag();
        gifts.putString("Reason", "дом");
        gifts.putUUID("ForWhom", ALEX);
        gifts.putLong("Since", 1000L);
        gifts.putLong("Last", 2000L);
        gifts.putLong("Hundreds", 3L);
        gifts.putLong("Together", 4000L);
        gifts.putDouble("HomeX", 100.5);
        gifts.putDouble("HomeZ", -200.5);
        CompoundTag sign = new CompoundTag();
        sign.putLong("At", HERE);
        sign.putString("World", "minecraft:the_nether");
        sign.putString("Goal", "mcfriend.sign.mine");
        sign.putLong("Since", 5000L);
        CompoundTag sample = ItemSaves.save(rescue);
        sample.put(Gifts.SAVED, gifts);
        sample.put(Signs.SAVED, sign);
        checkRoundTrip("life", sample, saved -> {
            Life loaded = new Life();
            ItemSaves.load(loaded, saved);
            return ItemSaves.save(loaded);
        });
    }

    // ---- mines ----

    @Test
    void underground() throws Exception {
        ListTag ore = new ListTag();
        ore.add(items("minecraft:raw_iron", 7));
        ore.add(items("minecraft:coal", 8));
        CompoundTag memories = new CompoundTag();
        memories.putString("mcfriend:fuse", "Помнишь взрыв?");
        memories.putString("mcfriend:lightning", "Помнишь молнию?");
        CompoundTag darkness = new CompoundTag();
        darkness.putLong("пещера", 1000L);
        darkness.putLong("шахта", 2000L);
        CompoundTag sample = new CompoundTag();
        sample.put("ШахтаТвояРуда", ore);
        sample.put("ШахтаВспомнить", memories);
        sample.put("ШахтаТемнота", darkness);
        checkRoundTrip("underground", sample, saved -> {
            Underground loaded = new Underground();
            loaded.load(saved);
            CompoundTag again = new CompoundTag();
            loaded.save(again);
            return again;
        });
    }

    private static CompoundTag mineAgain(CompoundTag saved) {
        Mine mine = new Mine();
        mine.load(saved);
        CompoundTag again = new CompoundTag();
        mine.save(again);
        return again;
    }

    @Test
    void mineWithThePlayer() throws Exception {
        String[] flags = {
            "ШахтаВнизу", "ШахтаРядомПриСпуске", "ШахтаЗанятПриСпуске", "ШахтаВместе", "ШахтаПросится",
            "ШахтаЖдётОтвета", "СамХочетВШахту", "СамХочетДраться"
        };
        CompoundTag sample = new CompoundTag();
        for (String flag : flags) {
            sample.putBoolean(flag, true);
        }

        sample.putLong("ШахтаСпустилсяВ", 1000L);
        sample.putLong("ШахтаЖдатьДо", 2000L);
        sample.putLong("ШахтаПрыгнутьДо", 3000L);
        sample.putLong("ШахтаВстретитьДо", 4000L);
        sample.putLong("ШахтаНеПроситьДо", 5000L);
        sample.putLong("ШахтаВход", HERE);
        sample.putLong("СамДеньЖребия", 6L);
        sample.putLong("СамДеньВШахте", 7L);
        sample.putLong("СамНочьЖребия", 8L);
        sample.putLong("СамНочьПросьбы", 9L);
        sample.putLong("СамНочьДраки", 10L);
        checkRoundTrip("mine", sample, TaskSavesTest::mineAgain);
        checkFlags(sample, TaskSavesTest::mineAgain, flags);
    }

    private static CompoundTag storey(long landing, int along, int first) {
        CompoundTag storey = new CompoundTag();
        storey.putLong("landing", landing);
        storey.putInt("along", along);
        storey.putIntArray("length", numbers(first, 2));
        storey.putIntArray("branchesUpTo", numbers(first + 2, 2));
        storey.putIntArray("branch", numbers(first + 4, 4));
        storey.putByteArray("closed", new byte[]{1, 0});
        storey.putByteArray("branchClosed", new byte[]{0, 1, 1, 0});
        return storey;
    }

    private static CompoundTag ownMineAgain(CompoundTag saved) {
        OwnMine mine = new OwnMine();
        mine.load(saved, NOW);
        CompoundTag again = new CompoundTag();
        mine.save(again);
        return again;
    }

    @Test
    void ownMine() throws Exception {
        CompoundTag trip = new CompoundTag();
        trip.putUUID("owner", ALEX);
        trip.putUUID("orderedBy", SAM);
        trip.putLong("start", 1000L);
        trip.putInt("quota", 20);
        trip.putIntArray("share", numbers(21, 3));
        trip.putIntArray("got", numbers(31, 3));
        trip.putIntArray("kinds", numbers(41, 3 * OwnMine.KIND));
        trip.putString("step", OwnMine.Step.FROM_GIVE.savedName);
        trip.putString("goal", OwnMine.Goal.DIAMOND.savedName);
        trip.putBoolean("follow", true);
        trip.putString("quit", "позвали");
        trip.putLong("notBefore", 2000L);
        trip.putBoolean("guest", true);
        trip.putInt("scared", 81);
        trip.putInt("dug", 82);
        trip.putInt("dry", 83);
        trip.putBoolean("upself", true);
        CompoundTag mine = new CompoundTag();
        mine.putLong("entry", HERE);
        mine.putLongArray("steps", new long[]{HERE, cell(-1199, -41, 3456)});
        mine.put("floor0", storey(THERE, 1, 2));
        mine.put("floor1", storey(FAR, 3, 9));
        // A storey not dug yet.
        mine.put("floor2", new CompoundTag());
        mine.putLongArray("crumbs", new long[]{cell(1, 2, 3), cell(2, 2, 3)});
        mine.putLongArray("danger", new long[]{cell(3, 2, 3), cell(4, 2, 3)});
        mine.putLongArray("walls", new long[]{cell(5, 2, 3), cell(6, 2, 3)});
        mine.putBoolean("button", true);
        mine.putUUID("rainOwner", SAM);
        mine.putLong("rainSince", 3000L);
        mine.putString("rainGoal", OwnMine.Goal.TOP.savedName);
        mine.put("trip", trip);
        CompoundTag sample = in("СвояШахта", mine);
        checkRoundTrip("own_mine", sample, TaskSavesTest::ownMineAgain);
        checkFlags(
            sample, TaskSavesTest::ownMineAgain, "СвояШахта/button", "СвояШахта/trip/follow", "СвояШахта/trip/guest",
            "СвояШахта/trip/upself"
        );
    }

    private static CompoundTag shownOre(long where, Underground.Ore ore, long time) {
        CompoundTag shown = new CompoundTag();
        shown.putLong("где", where);
        shown.putString("руда", ore.savedName);
        shown.putLong("когда", time);
        return shown;
    }

    private static CompoundTag pickaxeAgain(CompoundTag saved) {
        Pickaxe pickaxe = new Pickaxe();
        pickaxe.load(saved);
        CompoundTag again = new CompoundTag();
        pickaxe.save(again);
        return again;
    }

    @Test
    void pickaxe() throws Exception {
        String[] flags = {"КиркаОкноЖдёт", "КиркаТрещала", "КиркаПросил", "КиркаТыБылТут", "КиркаНесётКровать"};
        CompoundTag sample = new CompoundTag();
        for (String flag : flags) {
            sample.putBoolean(flag, true);
        }

        ListTag ownOre = new ListTag();
        ownOre.add(items("minecraft:diamond", 3));
        ownOre.add(items("minecraft:raw_gold", 4));
        ListTag shown = new ListTag();
        shown.add(shownOre(HERE, Underground.Ore.IRON, 1000L));
        shown.add(shownOre(THERE, Underground.Ore.LAPIS, 2000L));
        sample.put("КиркаСвояРуда", ownOre);
        sample.put("КиркаПоказал", shown);
        sample.putLong("КиркаСломалась", 3000L);
        sample.putLong("КиркаКроватьСна", FAR);
        sample.putLong("КиркаПроснулся", 4000L);
        checkRoundTrip("pickaxe", sample, TaskSavesTest::pickaxeAgain);
        checkFlags(sample, TaskSavesTest::pickaxeAgain, flags);
    }

    // ---- iron and wood ----

    private static CompoundTag ironAgain(CompoundTag saved) {
        IronStock iron = new IronStock();
        iron.readIt(saved);
        CompoundTag again = new CompoundTag();
        iron.saved(again);
        return again;
    }

    @Test
    void ironStock() throws Exception {
        String[] flags = {
            "ЖелезоПросил", "ЖелезоПросилКамень", "ЖелезоПечкаНаУлице", "ЖелезоСказалУПечки", "ЖелезоСломанаСвоя"
        };
        CompoundTag sample = new CompoundTag();
        for (String flag : flags) {
            sample.putBoolean(flag, true);
        }

        sample.putInt("ЖелезоПросилНужно", 11);
        sample.putLong("ЖелезоПечка", HERE);
        sample.putLong("ЖелезоПлавит", THERE);
        sample.putInt("ЖелезоПечкаЗаперта", 12);
        sample.putInt("ЖелезоПоложил", 13);
        sample.putInt("ЖелезоЗабрал", 14);
        sample.putInt("ЖелезоЧужого", 15);
        sample.putInt("ЖелезоДолг", 16);
        sample.putInt("ЖелезоДолгЧто", IronStock.What.FUEL.ordinal());
        sample.putUUID("ЖелезоДолгКто", ALEX);
        sample.putString("ЖелезоДолгВещь", "minecraft:charcoal");
        sample.putLong("ЖелезоСломана", FAR);
        sample.putInt("ЖелезоСЗемли", 17);
        sample.putInt("ЖелезоСЗемлиТоплива", 18);
        sample.putString("ЖелезоТопливо", "minecraft:coal");
        sample.putUUID("ЖелезоСломалКто", SAM);
        checkRoundTrip("iron_stock", sample, TaskSavesTest::ironAgain);
        checkFlags(sample, TaskSavesTest::ironAgain, flags);
    }

    private static CompoundTag woodAgain(CompoundTag saved) {
        WoodStock wood = new WoodStock();
        wood.readIt(saved, NOW);
        CompoundTag again = new CompoundTag();
        wood.saved(again);
        return again;
    }

    @Test
    void woodStock() throws Exception {
        CompoundTag sample = new CompoundTag();
        sample.putLong("ДеревоНетДо", 1000L);
        sample.putBoolean("ДеревоПросил", true);
        sample.putLong("ДеревоУличныйВерстак", HERE);
        sample.putLong("КаменьНетДо", 2000L);
        sample.putBoolean("КаменьПросил", true);
        sample.putLong("КаменьЛесенка", THERE);
        sample.putInt("КаменьЛесенкаКуда", 3);
        sample.putInt("КаменьЛесенкаГлубже", 4);
        checkRoundTrip("wood_stock", sample, TaskSavesTest::woodAgain);
        checkFlags(sample, TaskSavesTest::woodAgain, "ДеревоПросил", "КаменьПросил");
    }
}
