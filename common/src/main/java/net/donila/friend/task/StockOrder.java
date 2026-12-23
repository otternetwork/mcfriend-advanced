package net.donila.friend.task;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.box.SlotStore;
import net.donila.friend.box.Storage;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.home.StorageMarks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

// Какое хранилище дома для вещи лучше. Порядок (меньше - лучше):
// 1) хранилище, откуда Боря эту вещь взял (ORIGIN) - взятое возвращается на место;
// 2) Борино хранилище (лапка, StorageMarks), если в доме такие есть: своё он кладёт сначала туда; когда там полно -
//    в остальные хранилища дома (NOT_HIS прибавляется к рангу, но хранилище остаётся годным);
// 3) по содержимому: там уже лежит та же вещь (SAME), большинство вещей там того же рода (KIND: руда и слитки, еда и
//    семена, дерево, инструменты и броня, блоки, прочее), пустое (EMPTY) и последним - с чужим (UNRELATED), чтобы
//    мешок не стоял забитым, когда подходящего места нет.
// Ничего не запрещает: годится любое хранилище дома, где для вещи есть место. Без лапок в доме и без взятого всё как
// раньше, только с сортировкой по роду вместо «ближайшее».
// По мотивам MrGlany/myfriend-Borya-reborn task/StockSorting и task/ChestKnowledge (возврат взятого) и
// Serj-Kir/mcfriend-remake box/Сортировка (роды и «пустые - в последнюю очередь»).
final class StockOrder {
    static final int ORIGIN = 0;
    static final int SAME = 1;
    static final int KIND = 2;
    static final int EMPTY = 3;
    static final int UNRELATED = 4;
    static final int NOT_HIS = 10;
    // Из чужого (не Бориного) хранилища еды - понемногу: на столько сытости, не на полный запас.
    static final double FOOD_FROM_OTHERS = 4.0;
    // Сколько помнить, откуда взял: 10 минут, не больше 64 вещей.
    static final long REMEMBERS = 12000L;
    static final int REMEMBERS_ITEMS = 64;
    private static final Map<UUID, Deque<Origin>> ORIGINS = new HashMap<>();
    private static final TagKey<Item> INGOTS = common("ingots");
    private static final TagKey<Item> NUGGETS = common("nuggets");
    private static final TagKey<Item> GEMS = common("gems");
    private static final TagKey<Item> DUSTS = common("dusts");
    private static final TagKey<Item> RAW_MATERIALS = common("raw_materials");
    private static final TagKey<Item> ORES = common("ores");
    private static final TagKey<Item> SEEDS = common("seeds");
    private static final TagKey<Item> CROPS = common("crops");

    private StockOrder() {
    }

    enum Kind {
        TOOLS,
        WOOD,
        FOOD,
        ORE,
        BLOCKS,
        OTHER
    }

    // Общие теги 1.21.1 (c:ingots, c:ores...) - на всех трёх лоадерах.
    private static TagKey<Item> common(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    static Kind kind(ItemStack s) {
        if (s.isDamageableItem() || s.getItem() instanceof ArrowItem) {
            return Kind.TOOLS;
        } else if (WoodenThings.log(s)
            || s.is(ItemTags.LOGS)
            || s.is(ItemTags.PLANKS)
            || s.is(ItemTags.WOODEN_SLABS)
            || s.is(ItemTags.WOODEN_STAIRS)
            || s.is(ItemTags.WOODEN_FENCES)
            || s.is(ItemTags.WOODEN_DOORS)
            || s.is(ItemTags.WOODEN_TRAPDOORS)
            || s.is(ItemTags.WOODEN_PRESSURE_PLATES)
            || s.is(ItemTags.WOODEN_BUTTONS)
            || s.is(ItemTags.BAMBOO_BLOCKS)
            || s.is(Items.STICK)
            || s.is(Items.BAMBOO)
            || s.is(Items.CHEST)) {
            return Kind.WOOD;
        } else if (s.has(DataComponents.FOOD)
            || s.is(ItemTags.SAPLINGS)
            || s.is(ItemTags.VILLAGER_PLANTABLE_SEEDS)
            || s.is(SEEDS)
            || s.is(CROPS)) {
            return Kind.FOOD;
        } else if (ore(s)) {
            return Kind.ORE;
        } else if (s.getItem() instanceof BlockItem) {
            return Kind.BLOCKS;
        } else {
            return Kind.OTHER;
        }
    }

    private static boolean ore(ItemStack s) {
        if (Underground.ore2(s) || s.is(INGOTS) || s.is(NUGGETS) || s.is(GEMS) || s.is(DUSTS) || s.is(RAW_MATERIALS)
            || s.is(ORES)) {
            return true;
        }

        String path = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        return path.endsWith("_ore") || path.startsWith("raw_") || path.endsWith("_ingot") || path.endsWith("_nugget")
            || s.is(Items.CHARCOAL)
            || s.is(Items.QUARTZ)
            || s.is(Items.AMETHYST_SHARD)
            || s.is(Items.NETHERITE_SCRAP)
            || s.is(Items.ANCIENT_DEBRIS)
            || s.is(Items.GLOWSTONE_DUST);
    }

    // Что лежит в хранилище - копии, только смотреть.
    record Contents(List<ItemStack> items, Kind main) {
        boolean empty() {
            return this.items.isEmpty();
        }

        boolean holds(ItemStack s) {
            for (ItemStack there : this.items) {
                if (ItemStack.isSameItemSameComponents(there, s)) {
                    return true;
                }
            }

            return false;
        }
    }

    static Contents contents(Container box) {
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < box.getContainerSize(); i++) {
            if (!box.getItem(i).isEmpty()) {
                items.add(box.getItem(i).copy());
            }
        }

        return new Contents(items, main(items));
    }

    static Contents contents(SlotStore store) {
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < store.size(); i++) {
            ItemStack there = store.look(i);
            if (!there.isEmpty()) {
                items.add(there);
            }
        }

        return new Contents(items, main(items));
    }

    // Род большинства (по стопкам) или null, если вперемешку или пусто.
    private static Kind main(List<ItemStack> items) {
        int[] counted = new int[Kind.values().length];
        for (ItemStack there : items) {
            counted[kind(there).ordinal()]++;
        }

        int best = 0;
        for (int i = 1; i < counted.length; i++) {
            if (counted[i] > counted[best]) {
                best = i;
            }
        }

        return !items.isEmpty() && counted[best] * 2 >= items.size() ? Kind.values()[best] : null;
    }

    // Насколько хранилище подходит по содержимому (без лапки и без места взятого).
    static int fit(Contents contents, ItemStack s) {
        if (contents.holds(s)) {
            return SAME;
        } else if (contents.empty()) {
            return EMPTY;
        } else {
            return contents.main() == kind(s) ? KIND : UNRELATED;
        }
    }

    // Добавка за то, что хранилище не Борино, когда Борины в доме есть.
    static int notHis(ServerLevel level, BlockPos where, boolean marksInHome) {
        return marksInHome && !StorageMarks.marked(level, where) ? NOT_HIS : 0;
    }

    static boolean marksInHome(ServerLevel level, BoryaEntity who) {
        return StorageMarks.anyIn(level, who.home().home());
    }

    // Ранг хранилища для вещи, которую Боря несёт сам (Blocks, Wood, OreIntoChest): лапка, потом содержимое.
    static int rank(ServerLevel level, BlockPos where, boolean marksInHome, Container box, SlotStore store, ItemStack sample) {
        Contents contents = box != null ? contents(box) : store != null ? contents(store) : new Contents(List.of(), null);
        return notHis(level, where, marksInHome) + (sample.isEmpty() ? EMPTY : fit(contents, sample));
    }

    // Хранилище дома, куда Excess кладёт лишнее.
    private record Candidate(BlockPos where, double distance, boolean meatStock, Contents contents, int notHis, Container box,
        SlotStore store) {
        boolean room(ItemStack s) {
            return this.box != null ? Excess.placeExists(this.box, List.of(s), this.meatStock) : Excess.placeExists(this.store, List.of(s));
        }
    }

    // Те же хранилища, что Excess.chest всегда брал: в доме, по правилу Excess.storage, не дальше far от Бори.
    private static List<Candidate> candidates(BoryaEntity who, ServerLevel level, double far, Predicate<BlockPos> candidate) {
        List<Candidate> found = new ArrayList<>();
        HomeMemory.Home home = who.home().home();
        if (home == null || Math.hypot(who.getX() - home.x(), who.getZ() - home.z()) > far + 24.0) {
            return found;
        }

        boolean marksInHome = StorageMarks.anyIn(level, home);
        int cx = Mth.floor(home.x());
        int cz = Mth.floor(home.z());
        for (BlockPos p : BlockPos.betweenClosed(cx - 24, home.lower() - 1, cz - 24, cx + 24, home.top() + 1, cz + 24)) {
            if (!candidate.test(p)) continue;
            // Ловушки отсекает сам Storage (storage() ниже); Box.trapped здесь отсёк бы и ящики Storage Drawers:
            // с улучшением «редстоун» они всегда источник сигнала.
            if (!level.isLoaded(p) || !BoryaBed.inHome(home, p)) continue;
            boolean meatStock = Butchercraft.meatStock(level, p);
            if (!Excess.storage(who, level, p, meatStock)) continue;
            double d = who.distanceToSqr(Vec3.atCenterOf(p));
            if (d > far * far) continue;
            Container box = Box.at(level, p);
            SlotStore store = box == null ? Storage.handler(level, p) : null;
            if (box != null || store != null) {
                found.add(new Candidate(p.immutable(), d, meatStock, box != null ? contents(box) : contents(store),
                    notHis(level, p, marksInHome), box, store));
            }
        }

        return found;
    }

    private static int rank(ServerLevel level, Candidate at, ItemStack s, BlockPos origin) {
        if (origin != null && same(level, origin, at.where())) {
            return ORIGIN;
        }

        return at.notHis() + fit(at.contents(), s);
    }

    // Куда нести лишнее (Excess.chest): хранилище, лучшее хоть для одной вещи из лишнего; при равном ранге - ближе.
    static BlockPos chest(BoryaEntity who, ServerLevel level, double far, Predicate<BlockPos> candidate) {
        List<ItemStack> excess = Excess.excess(who);
        if (excess.isEmpty()) {
            return null;
        }

        List<Candidate> found = candidates(who, level, far, candidate);
        if (found.isEmpty()) {
            return null;
        }

        List<BlockPos> origins = new ArrayList<>(excess.size());
        for (ItemStack s : excess) {
            origins.add(origin(who, level, s));
        }

        Candidate best = null;
        int bestRank = Integer.MAX_VALUE;
        for (Candidate at : found) {
            for (int i = 0; i < excess.size(); i++) {
                ItemStack s = excess.get(i);
                if (!at.room(s)) continue;
                int rank = rank(level, at, s, origins.get(i));
                if (rank < bestRank || rank == bestRank && at.distance() < best.distance()) {
                    best = at;
                    bestRank = rank;
                }
            }
        }

        return best == null ? null : best.where();
    }

    // У хранилища here - что из лишнего класть именно сюда: то, для чего лучше места в доме нет (при равном - сюда,
    // раз Боря уже тут). Остальное он отнесёт следующим (TowardTheChest.next).
    static Predicate<ItemStack> belongsHere(BoryaEntity who, ServerLevel level, BlockPos here, double far) {
        List<Candidate> found = candidates(who, level, far, pos -> true);
        Candidate at = null;
        for (Candidate c : found) {
            if (c.where().equals(here)) {
                at = c;
            }
        }

        if (at == null) {
            // Это место уже не среди хранилищ дома (или дальше far) - не сортируем, кладём как раньше.
            return s -> true;
        }

        Candidate chosen = at;
        return s -> {
            BlockPos origin = origin(who, level, s);
            int rankHere = rank(level, chosen, s, origin);
            for (Candidate c : found) {
                if (c != chosen && c.room(s) && rank(level, c, s, origin) < rankHere) {
                    return false;
                }
            }

            return true;
        };
    }

    // Одно и то же хранилище: то же место или вторая половина того же двойного сундука.
    private static boolean same(ServerLevel level, BlockPos a, BlockPos b) {
        return a.equals(b) || b.equals(StorageMarks.otherHalf(level, a));
    }

    // Сколько сытости набрать из этого хранилища за раз (Eat): из Бориного или когда Бориных в доме нет - полный
    // запас, как раньше; из чужого хранилища дома - понемногу, но хоть одну штуку. Не дома (сундук в доме жителя) -
    // как раньше: это другое правило (Eat, VillagerHome).
    static double foodEnough(BoryaEntity who, ServerLevel level, BlockPos chest, double full) {
        HomeMemory.Home home = who.home().home();
        if (chest == null || home == null || !BoryaBed.inHome(home, chest) || !StorageMarks.anyIn(level, home)
            || StorageMarks.marked(level, chest)) {
            return full;
        }

        McFriend.LOGGER.info("Боря: голоден — хранилище {} не Борино, беру из него понемногу", chest.toShortString());
        return Math.min(full, Math.max(FOOD_FROM_OTHERS, Eat.stock(who) + 0.1));
    }

    // Откуда взято: запомнить, чтобы лишнее из этого вернуть туда же.
    private record Origin(ItemStack one, ResourceKey<Level> dimension, BlockPos where, long when) {
    }

    // Копия мешка - до того, как брать из хранилища (took сравнит с тем, что стало).
    static List<ItemStack> snapshot(Container bag) {
        List<ItemStack> copy = new ArrayList<>(bag.getContainerSize());
        for (int i = 0; i < bag.getContainerSize(); i++) {
            copy.add(bag.getItem(i).copy());
        }

        return copy;
    }

    // Чего в мешке стало больше после хранилища from - то взято оттуда.
    static void took(BoryaEntity who, ServerLevel level, BlockPos from, List<ItemStack> before) {
        List<ItemStack> after = snapshot(who.bag());
        List<ItemStack> seen = new ArrayList<>();
        for (ItemStack s : after) {
            if (s.isEmpty() || seen.stream().anyMatch(was -> ItemStack.isSameItemSameComponents(was, s))) continue;
            seen.add(s);
            if (count(after, s) > count(before, s)) {
                remember(who, level, from, s);
            }
        }
    }

    private static int count(List<ItemStack> items, ItemStack like) {
        int n = 0;
        for (ItemStack s : items) {
            if (ItemStack.isSameItemSameComponents(s, like)) {
                n += s.getCount();
            }
        }

        return n;
    }

    private static void remember(BoryaEntity who, ServerLevel level, BlockPos from, ItemStack what) {
        Deque<Origin> origins = ORIGINS.computeIfAbsent(who.getUUID(), id -> new ArrayDeque<>());
        origins.removeIf(o -> ItemStack.isSameItemSameComponents(o.one(), what));
        origins.addLast(new Origin(what.copyWithCount(1), level.dimension(), from.immutable(), level.getGameTime()));
        while (origins.size() > REMEMBERS_ITEMS) {
            origins.removeFirst();
        }
    }

    // Откуда Боря взял такую вещь, если помнит и там всё ещё хранилище, или null.
    static BlockPos origin(BoryaEntity who, ServerLevel level, ItemStack what) {
        Deque<Origin> origins = ORIGINS.get(who.getUUID());
        if (origins == null) {
            return null;
        }

        long now = level.getGameTime();
        for (Iterator<Origin> it = origins.iterator(); it.hasNext(); ) {
            Origin o = it.next();
            if (now < o.when() || now - o.when() > REMEMBERS) {
                it.remove();
            } else if (o.dimension() == level.dimension() && ItemStack.isSameItemSameComponents(o.one(), what)) {
                return level.isLoaded(o.where()) && Storage.is(level, o.where()) ? o.where() : null;
            }
        }

        return null;
    }
}
