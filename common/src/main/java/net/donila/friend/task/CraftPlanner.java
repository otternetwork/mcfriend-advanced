package net.donila.friend.task;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;

/**
 * Планировщик заказа: как сделать N штук вещи из того, что есть в мешке и в сундуках дома. Планирует сразу всю
 * партию на копии запаса (что откуда списать, что сделать по дороге, что останется - вёдра, лишние доски, топливо
 * печки), а не один следующий шаг: так нет качелей «сделал блок - следующий план его разобрал». Рецепты - только
 * верстак (обычные, не особые), печь, камнерез и кузнечный стол (перековка, без отделки), без NBT на выходе и на
 * входе (кроме неношеной основы кузнечного стола). Камнерез и кузнечный стол - только если стоят у дома. Петли
 * (блок - слитки - блок), глубина, число узлов и разветвление тегов ограничены. Чего нет и не сделать, попадает в
 * «не хватает» (второй, мягкий проход) - ради этого заказ идёт за деревом, в добычу или просит игроков.
 *
 * <p>Индекс рецептов строится один раз на {@link RecipeManager}: после {@code /reload} менеджер новый, индекс тоже.
 *
 * <p>По мотивам Sollarix/mcfriend-advanced PR #289 {@code OrderPlanner} (партия против копии запаса, путь от петель,
 * предел глубины и узлов, рецепты по id) и MrGlany/myfriend-Borya-reborn {@code CraftRecipePlanner} (листья
 * «добыть / попросить», верстак и печь как зависимости); камнерез и кузнечный стол - по мотивам Velcheor137/borya_ai
 * 85356ac {@code craft/Recipes}, {@code craft/Planner}; исходный код DoNila.
 */
public final class CraftPlanner {
    static final int DEPTH = 8;
    static final int NODES = 2000;
    static final int ALTERNATIVES = 4;
    /** Столько вариантов за план order проверяет на два шага вперёд: в больших сборках их сотни. */
    static final int GLANCES = 2000;
    static final int WAYS = 6;
    /**
     * Самые обычные вещи: из равных вариантов места они первыми - их и добывать, и просить у игрока (в мире без камня
     * он просит булыжник, а не чернокамень, первый по id). Дальше - прочие ванильные, потом вещи модов.
     */
    static final List<Item> COMMON = List.of(Items.COBBLESTONE, Items.OAK_LOG, Items.OAK_PLANKS);
    private static final Map<RecipeManager, Map<Item, List<Way>>> INDEX = new WeakHashMap<>();
    private final Map<Item, List<Way>> ways;
    private final Map<Item, Integer> bag;
    private final Map<Item, Integer> stored;
    private final boolean tableNear;
    private final boolean furnaceNear;
    private final Set<Station> stationsNear;
    /** Что этому заказу добыть не вышло (подзаказ кончился, а больше не стало): как «только попросить». */
    private final Set<Item> unobtainable;
    private Item target = Items.AIR;
    private boolean lenient;
    private int budget;
    private int glances;
    private Map<Item, Integer> initial = new HashMap<>();
    private Map<Item, Integer> produced = new HashMap<>();
    private Map<Item, Integer> taken = new HashMap<>();
    private Map<Item, Integer> missing = new LinkedHashMap<>();
    private final List<Step> steps = new ArrayList<>();
    private final Set<Item> path = new HashSet<>();

    /** Где делается вещь: верстак (или в руках), печь, камнерез, кузнечный стол. */
    public enum Station {
        CRAFT,
        FURNACE,
        /** Камнерезом и кузнечным столом Боря только пользуется, если они есть у дома: сам не ставит. */
        STONECUTTER,
        SMITHING
    }

    /**
     * Один способ сделать вещь: рецепт верстака, печи, камнереза или кузнечного стола. slots - варианты предметов на
     * каждое непустое место (у кузнечного стола - шаблон, основа, добавка).
     */
    public record Way(
        ResourceLocation id, Item output, int made, List<List<Item>> slots, List<Integer> cells, int width, int height, boolean shaped, Station station, int cook
    ) {
        public boolean smelt() {
            return this.station == Station.FURNACE;
        }

        /** Нужен верстак: рецепт больше 2 на 2. */
        public boolean table() {
            return this.station == Station.CRAFT && (this.shaped ? this.width > 2 || this.height > 2 : this.slots.size() > 4);
        }

        public int gridWidth() {
            return this.shaped ? this.width : (this.slots.size() > 4 ? 3 : 2);
        }

        public int gridHeight() {
            return this.shaped ? this.height : (this.slots.size() > 4 ? 3 : 2);
        }
    }

    /** Шаг плана: способ, выбранный предмет на каждое место и сколько раз сделать. */
    public record Step(Way way, List<Item> inputs, int times) {
    }

    /**
     * План партии. fetch - что взять из сундуков, missing - чего нет и не сделать (пусто - план полный), uses - всё,
     * что план тратит или делает, heat - тиков работы печки, table/furnace - верстак или печку надо поставить свои.
     */
    public record Plan(
        Item target, List<Step> steps, Map<Item, Integer> fetch, Map<Item, Integer> missing, Set<Item> uses, int heat, int made, boolean table, boolean furnace
    ) {
        public boolean complete() {
            return this.missing.isEmpty();
        }
    }

    public CraftPlanner(Map<Item, List<Way>> ways, Map<Item, Integer> bag, Map<Item, Integer> stored, boolean tableNear, boolean furnaceNear) {
        this(ways, bag, stored, tableNear, furnaceNear, Set.of());
    }

    /** stationsNear - камнерез и кузнечный стол, что стоят у дома: способы через остальные станки не в счёт. */
    public CraftPlanner(
        Map<Item, List<Way>> ways, Map<Item, Integer> bag, Map<Item, Integer> stored, boolean tableNear, boolean furnaceNear, Set<Station> stationsNear
    ) {
        this(ways, bag, stored, tableNear, furnaceNear, stationsNear, Set.of());
    }

    /**
     * unobtainable - что заказу уже не удалось добыть: такие вещи идут после остальных вариантов места, как «только
     * попросить», и следующий вариант (булыжник вместо глубинного) получает свою очередь.
     */
    public CraftPlanner(
        Map<Item, List<Way>> ways,
        Map<Item, Integer> bag,
        Map<Item, Integer> stored,
        boolean tableNear,
        boolean furnaceNear,
        Set<Station> stationsNear,
        Set<Item> unobtainable
    ) {
        this.ways = ways;
        this.bag = bag;
        this.stored = stored;
        this.tableNear = tableNear;
        this.furnaceNear = furnaceNear;
        this.stationsNear = stationsNear;
        this.unobtainable = unobtainable;
    }

    /** Индекс «вещь - способы её сделать» для этого менеджера рецептов (сервера или клиента). */
    public static Map<Item, List<Way>> index(RecipeManager recipes, RegistryAccess access) {
        synchronized (INDEX) {
            Map<Item, List<Way>> known = INDEX.get(recipes);
            if (known == null) {
                known = build(recipes, access);
                INDEX.put(recipes, known);
            }

            return known;
        }
    }

    private static Map<Item, List<Way>> build(RecipeManager recipes, RegistryAccess access) {
        List<RecipeHolder<?>> all = new ArrayList<>(recipes.getRecipes());
        all.sort(Comparator.comparing(holder -> holder.id().toString()));
        Map<Item, List<Way>> known = new HashMap<>();
        // Места рецепта кузнечного стола закрыты (нет getIngredients): варианты - перебором предметов игры, один раз.
        List<Item> everything = all.stream().anyMatch(holder -> holder.value() instanceof SmithingTransformRecipe) ? anyItems() : List.of();
        for (RecipeHolder<?> holder : all) {
            Way way = way(holder.id(), holder.value(), access, everything);
            if (way != null) {
                known.computeIfAbsent(way.output(), output -> new ArrayList<>()).add(way);
            }
        }

        for (Map.Entry<Item, List<Way>> entry : known.entrySet()) {
            entry.setValue(List.copyOf(entry.getValue()));
        }

        return Collections.unmodifiableMap(known);
    }

    private static Way way(ResourceLocation id, Recipe<?> recipe, RegistryAccess access, List<Item> everything) {
        Station station = station(recipe);
        if (station == null || recipe.isSpecial()) {
            return null;
        }

        boolean smelt = station == Station.FURNACE;
        ItemStack result = recipe.getResultItem(access);
        if (result.isEmpty() || !result.getComponentsPatch().isEmpty()) {
            return null;
        }

        List<List<Item>> slots = new ArrayList<>();
        List<Integer> cells = new ArrayList<>();
        if (recipe instanceof SmithingTransformRecipe smithing) {
            List<Item> templates = new ArrayList<>();
            List<Item> bases = new ArrayList<>();
            List<Item> additions = new ArrayList<>();
            for (Item item : everything) {
                ItemStack probe = new ItemStack(item);
                if (smithing.isTemplateIngredient(probe)) {
                    templates.add(item);
                }

                if (smithing.isBaseIngredient(probe)) {
                    bases.add(item);
                }

                if (smithing.isAdditionIngredient(probe)) {
                    additions.add(item);
                }
            }

            if (templates.isEmpty() || bases.isEmpty() || additions.isEmpty()) {
                return null;
            }

            slots.addAll(List.of(List.copyOf(templates), List.copyOf(bases), List.copyOf(additions)));
            cells.addAll(List.of(0, 1, 2));
        } else {
            List<Ingredient> ingredients = recipe.getIngredients();
            for (int i = 0; i < ingredients.size(); i++) {
                Ingredient ingredient = ingredients.get(i);
                if (ingredient.isEmpty()) {
                    continue;
                }

                List<Item> options = options(ingredient, smelt);
                if (options.isEmpty()) {
                    return null;
                }

                slots.add(options);
                cells.add(i);
            }

            if (takesToolsApart(slots, result.getItem())) {
                return null;
            }
        }

        if (slots.isEmpty() || slots.size() > 9 || (smelt || station == Station.STONECUTTER) && slots.size() != 1) {
            return null;
        }

        boolean shaped = recipe instanceof ShapedRecipe;
        int width = shaped ? ((ShapedRecipe)recipe).getWidth() : 0;
        int height = shaped ? ((ShapedRecipe)recipe).getHeight() : 0;
        if (width > 3 || height > 3) {
            return null;
        }

        int cook = smelt ? Math.max(1, ((AbstractCookingRecipe)recipe).getCookingTime()) : 0;
        return new Way(id, result.getItem(), result.getCount(), List.copyOf(slots), List.copyOf(cells), width, height, shaped, station, cook);
    }

    // Плавильная печь своих рецептов не даёт: она идёт вместо обычной там, где её рецепт делает то же (Stations).
    private static Station station(Recipe<?> recipe) {
        if (recipe.getType() == RecipeType.CRAFTING && (recipe instanceof ShapedRecipe || recipe instanceof ShapelessRecipe)) {
            return Station.CRAFT;
        } else if (recipe.getType() == RecipeType.SMELTING && recipe instanceof AbstractCookingRecipe) {
            return Station.FURNACE;
        } else if (recipe.getType() == RecipeType.STONECUTTING && recipe instanceof StonecutterRecipe) {
            return Station.STONECUTTER;
        } else if (recipe.getType() == RecipeType.SMITHING && recipe instanceof SmithingTransformRecipe) {
            return Station.SMITHING;
        } else {
            return null;
        }
    }

    // Все предметы игры по id, без воздуха и барьера.
    private static List<Item> anyItems() {
        TreeMap<String, Item> byId = new TreeMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR && item != Items.BARRIER) {
                byId.put(BuiltInRegistries.ITEM.getKey(item).toString(), item);
            }
        }

        return List.copyOf(byId.values());
    }

    /**
     * Варианты места по id; предметы с NBT (зелья, особые ингредиенты модов) не годятся. Инструмент, оружие и броня -
     * только там, где названы одни они (лук в раздатчике, ножницы любого мода), а не вместе с простыми вещами: новый меч
     * не сырьё. В печь - никогда: железный меч ради самородков не плавит.
     */
    static List<Item> options(Ingredient ingredient, boolean smelt) {
        TreeMap<String, Item> byId = new TreeMap<>();
        for (ItemStack stack : ingredient.getItems()) {
            if (CraftStock.plain(stack) && stack.getItem() != Items.BARRIER) {
                byId.put(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getItem());
            }
        }

        if (smelt || !byId.values().stream().allMatch(CraftPlanner::wearsOut)) {
            byId.values().removeIf(CraftPlanner::wearsOut);
        }

        return List.copyOf(byId.values());
    }

    // Рецепт из одних инструментов, оружия или брони (железный меч -> слитки у модов) - разборка, а не способ сделать.
    // Новый инструмент из инструментов (кирка, топор и лопата -> паксель) - способ.
    static boolean takesToolsApart(List<List<Item>> slots, Item output) {
        return !wearsOut(output) && slots.stream().allMatch(options -> options.stream().allMatch(CraftPlanner::wearsOut));
    }

    private static boolean wearsOut(Item item) {
        return new ItemStack(item).isDamageableItem();
    }

    /** Умеет ли Боря вообще делать такую вещь (есть рецепт верстака, печи, камнереза или кузнечного стола). */
    public static boolean knows(Map<Item, List<Way>> ways, Item item) {
        return ways.containsKey(item);
    }

    /** Станок, без которого вещь не сделать: все её способы - через него, а его у дома нет; null - такого нет. */
    public static Station lacking(Map<Item, List<Way>> ways, Item item, Set<Station> stationsNear) {
        List<Way> known = ways.getOrDefault(item, List.of());
        if (known.isEmpty() || known.stream().anyMatch(way -> !aside(way.station()) || stationsNear.contains(way.station()))) {
            return null;
        }

        return known.get(0).station();
    }

    /** Станки, которых Боря сам не ставит: только те, что стоят у дома. */
    static boolean aside(Station station) {
        return station == Station.STONECUTTER || station == Station.SMITHING;
    }

    /** Основы рецептов кузнечного стола (алмазные инструменты и броня): их берут и неношеными, с Damage:0. */
    public static Set<Item> smithingBases(Map<Item, List<Way>> ways) {
        Set<Item> bases = new HashSet<>();
        for (List<Way> known : ways.values()) {
            for (Way way : known) {
                if (way.station() == Station.SMITHING) {
                    bases.addAll(way.slots().get(1));
                }
            }
        }

        return bases;
    }

    /** Полный план, а если не выходит - план с «не хватает»; null - не выходит и так (петля, глубина, предел узлов). */
    public Plan plan(Item target, int count) {
        Plan strict = this.attempt(target, count, false);
        return strict != null ? strict : this.attempt(target, count, true);
    }

    private Plan attempt(Item target, int count, boolean lenient) {
        this.reset(target, lenient);
        if (!this.produce(target, count, 0)) {
            return null;
        }

        boolean table = !this.tableNear && this.steps.stream().anyMatch(step -> step.way().table());
        boolean furnace = !this.furnaceNear && this.steps.stream().anyMatch(step -> step.way().smelt());
        if (table || furnace) {
            // Свой верстак или печку сначала: сделать из запаса или взять из сундука, потом всё остальное.
            this.reset(target, lenient);
            if (table && !this.obtain(Items.CRAFTING_TABLE, 1, 1) || furnace && !this.obtain(Items.FURNACE, 1, 1) || !this.produce(target, count, 0)) {
                return null;
            }
        }

        Set<Item> uses = new HashSet<>();
        int heat = 0;
        int made = 0;
        for (Step step : this.steps) {
            uses.addAll(step.inputs());
            uses.add(step.way().output());
            if (step.way().smelt()) {
                heat += step.times() * step.way().cook();
            }

            if (step.way().output() == target) {
                made += step.times() * step.way().made();
            }
        }

        if (!this.fuel(heat, uses)) {
            return null;
        }

        if (table) {
            uses.add(Items.CRAFTING_TABLE);
        }

        if (furnace) {
            uses.add(Items.FURNACE);
        }

        uses.addAll(this.missing.keySet());
        Map<Item, Integer> fetch = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> entry : this.taken.entrySet()) {
            int fromChests = entry.getValue() - this.bag.getOrDefault(entry.getKey(), 0);
            if (fromChests > 0) {
                fetch.put(entry.getKey(), fromChests);
            }
        }

        return new Plan(target, List.copyOf(this.steps), fetch, new LinkedHashMap<>(this.missing), uses, heat, made, table, furnace);
    }

    private void reset(Item target, boolean lenient) {
        this.target = target;
        this.lenient = lenient;
        this.budget = NODES;
        this.glances = GLANCES;
        this.initial = new HashMap<>(this.stored);
        this.bag.forEach((item, howMany) -> this.initial.merge(item, howMany, Integer::sum));
        // Заказанная вещь из запаса не берётся: заказ - сделать новые.
        this.initial.remove(target);
        this.produced = new HashMap<>();
        this.taken = new HashMap<>();
        this.missing = new LinkedHashMap<>();
        this.steps.clear();
        this.path.clear();
    }

    private int available(Item item) {
        return this.produced.getOrDefault(item, 0) + this.initial.getOrDefault(item, 0);
    }

    private int take(Item item, int howMany) {
        int fromMade = Math.min(howMany, this.produced.getOrDefault(item, 0));
        if (fromMade > 0) {
            this.produced.merge(item, -fromMade, Integer::sum);
        }

        int fromStock = Math.min(howMany - fromMade, this.initial.getOrDefault(item, 0));
        if (fromStock > 0) {
            this.initial.merge(item, -fromStock, Integer::sum);
            this.taken.merge(item, fromStock, Integer::sum);
        }

        return fromMade + fromStock;
    }

    // Иметь howMany штук и потратить их: из запаса, а чего нет - сделать.
    private boolean obtain(Item item, int howMany, int depth) {
        if (item == this.target) {
            return false;
        }

        int need = howMany - this.take(item, howMany);
        if (need <= 0) {
            return true;
        }

        if (--this.budget < 0 || depth > DEPTH || this.path.contains(item)) {
            return false;
        }

        if (this.lenient && this.sourceHere(item) != Source.ASK || !this.ways.containsKey(item)) {
            return this.short2(item, need);
        }

        Saved before = this.save();
        if (this.produce(item, need, depth)) {
            if (this.lenient && this.asksAnew(before)) {
                // Сделать её можно только из того, что тоже надо просить (кожу - из кроличьей кожи): просить саму
                // вещь, а не её лист - игрок скорее принесёт кожу, и заказ увидит её сразу.
                this.restore(before);
                return this.short2(item, need);
            }

            this.take(item, need);
            return true;
        }

        return this.short2(item, need);
    }

    // С тех пор, как сохранено before, в «не хватает» прибавилось то, что можно только попросить.
    private boolean asksAnew(Saved before) {
        for (Map.Entry<Item, Integer> entry : this.missing.entrySet()) {
            if (entry.getValue() > before.missing().getOrDefault(entry.getKey(), 0) && this.sourceHere(entry.getKey()) == Source.ASK) {
                return true;
            }
        }

        return false;
    }

    private boolean short2(Item item, int need) {
        if (!this.lenient) {
            return false;
        }

        this.missing.merge(item, need, Integer::sum);
        return true;
    }

    // Распаковка сжатого блока, которого нет (блок сырой меди -> 9 сырой меди): при недостаче просить саму вещь, а не
    // блок. Блок в запасе есть - распаковывает, как раньше.
    private boolean unpacksMissing(Item item, Way way) {
        if (way.station() != Station.CRAFT || way.slots().size() != 1) {
            return false;
        }

        for (Item option : way.slots().get(0)) {
            if (this.available(option) > 0 || !this.packs(option, item)) {
                return false;
            }
        }

        return true;
    }

    // block собирается из одних item (9 сырой меди -> блок)
    private boolean packs(Item block, Item item) {
        for (Way back : this.ways.getOrDefault(block, List.of())) {
            if (!back.slots().isEmpty() && back.slots().stream().allMatch(slot -> slot.contains(item))) {
                return true;
            }
        }

        return false;
    }

    // Сделать хотя бы howMany штук (сделанное ложится в «сделано», лишнее остаётся там же).
    private boolean produce(Item item, int howMany, int depth) {
        List<Way> known = this.ranked(item);
        if (known.isEmpty()) {
            return false;
        }

        this.path.add(item);
        try {
            for (Way way : known) {
                if (this.budget <= 0) {
                    return false;
                }

                if (depth > 0 && this.lenient && this.unpacksMissing(item, way)) {
                    continue;
                }

                int times = (howMany + way.made() - 1) / way.made();
                Saved before = this.save();
                List<Item> chosen = this.fill(way, times, depth);
                if (chosen != null) {
                    this.steps.add(new Step(way, chosen, times));
                    this.produced.merge(item, times * way.made(), Integer::sum);
                    for (Item used : chosen) {
                        Item rest = used.getCraftingRemainingItem();
                        if (rest != null && rest != Items.AIR) {
                            this.produced.merge(rest, times, Integer::sum);
                        }
                    }

                    return true;
                }

                this.restore(before);
            }

            return false;
        } finally {
            this.path.remove(item);
        }
    }

    private List<Item> fill(Way way, int times, int depth) {
        List<Item> chosen = new ArrayList<>();
        for (List<Item> slot : way.slots()) {
            Item picked = null;
            for (Item option : this.order(slot, times)) {
                if (option == this.target || this.path.contains(option)) {
                    continue;
                }

                Saved before = this.save();
                if (this.obtain(option, times, depth + 1)) {
                    picked = option;
                    break;
                }

                this.restore(before);
                if (this.budget <= 0) {
                    return null;
                }
            }

            if (picked == null) {
                return null;
            }

            chosen.add(picked);
        }

        return chosen;
    }

    // Сначала то, что уже есть (больше - раньше), потом что можно сделать из запаса, потом что добыть, потом прочее;
    // из равных - обычное ({@link #commonness}), потом по id. Кроме имеющихся - не больше ALTERNATIVES вариантов: теги
    // модов бывают на десятки предметов.
    private List<Item> order(List<Item> slot, int howMany) {
        List<Item> inStock = new ArrayList<>();
        List<Item> others = new ArrayList<>();
        for (Item option : slot) {
            (this.available(option) > 0 ? inStock : others).add(option);
        }

        inStock.sort(Comparator.comparingInt(this::available).reversed());
        if (!inStock.isEmpty() && this.available(inStock.get(0)) >= howMany) {
            return inStock;
        }

        // Вариантов больше, чем пробуем: вперёд те, что точно выходят из запаса, хоть и через шаг (доски ушли на соседнее
        // место, но брёвна есть - выйдет и плита). В плане с «не хватает» важнее, что проще добыть: там порядок прежний.
        boolean lookAhead = !this.lenient && others.size() > ALTERNATIVES;
        Map<Item, Integer> promises = new HashMap<>();
        for (Item option : others) {
            boolean look = lookAhead && --this.glances >= 0;
            promises.put(option, look && this.fromStock(option, howMany, 1) ? 4
                : look && this.fromStock(option, howMany, 2) ? 3 : this.promise(option));
        }

        others.sort(Comparator.<Item>comparingInt(promises::get).reversed().thenComparingInt(CraftPlanner::commonness));
        List<Item> ordered = new ArrayList<>(inStock);
        ordered.addAll(others.subList(0, Math.min(ALTERNATIVES, others.size())));
        return ordered;
    }

    // Насколько вещь обещает получиться: 2 - есть способ из того, что уже есть; 1 - её можно добыть; 0 - прочее и то,
    // что добыть для этого заказа уже не вышло (как «только попросить»: из них просит самое обычное, commonness).
    private int promise(Item item) {
        for (Way way : this.ways.getOrDefault(item, List.of())) {
            boolean all = true;
            for (List<Item> slot : way.slots()) {
                if (slot.stream().noneMatch(option -> this.available(option) > 0)) {
                    all = false;
                    break;
                }
            }

            if (all) {
                return 2;
            }
        }

        if (this.unobtainable.contains(item)) {
            return 0;
        }

        return source(item) != Source.ASK ? 1 : 0;
    }

    // Выйдет ли howMany штук из запаса не больше чем за steps шагов. Одинаковые места берут одну и ту же вещь: её должно
    // хватить на все. Прикидка для порядка вариантов, сам план всё считает заново.
    private boolean fromStock(Item item, int howMany, int steps) {
        for (Way way : this.ways.getOrDefault(item, List.of())) {
            int times = (howMany + way.made() - 1) / way.made();
            Map<List<Item>, Integer> places = new HashMap<>();
            way.slots().forEach(slot -> places.merge(slot, times, Integer::sum));
            if (places.entrySet().stream().allMatch(place -> this.anyFromStock(place.getKey(), place.getValue(), steps))) {
                return true;
            }
        }

        return false;
    }

    private boolean anyFromStock(List<Item> slot, int need, int steps) {
        for (Item option : slot) {
            if (option == this.target || this.path.contains(option)) {
                continue;
            }

            int lacks = need - this.available(option);
            if (lacks <= 0) {
                return true;
            }

            if (steps > 1 && --this.glances >= 0 && this.fromStock(option, lacks, steps - 1)) {
                return true;
            }
        }

        return false;
    }

    // Чем меньше, тем обычнее: место в COMMON, потом прочие ванильные вещи, потом вещи модов.
    private static int commonness(Item item) {
        int listed = COMMON.indexOf(item);
        if (listed >= 0) {
            return listed;
        }

        return "minecraft".equals(BuiltInRegistries.ITEM.getKey(item).getNamespace()) ? COMMON.size() : COMMON.size() + 1;
    }

    // Откуда брать для этого заказа: что добыть уже не вышло - только попросить.
    private Source sourceHere(Item item) {
        return this.unobtainable.contains(item) ? Source.ASK : source(item);
    }

    // Способы по тому, насколько их места закрываются запасом и добычей; при равенстве - печь, потом по id.
    private List<Way> ranked(Item item) {
        List<Way> known = new ArrayList<>(this.ways.getOrDefault(item, List.of()));
        known.removeIf(way -> aside(way.station()) && !this.stationsNear.contains(way.station()));
        Map<Way, Integer> score = new HashMap<>();
        for (Way way : known) {
            int points = 0;
            for (List<Item> slot : way.slots()) {
                int best = 0;
                for (Item option : slot) {
                    if (option == this.target || this.path.contains(option)) {
                        continue;
                    }

                    best = Math.max(best, this.available(option) > 0 ? 3 : (this.sourceHere(option) != Source.ASK ? 2 : (this.ways.containsKey(option) ? 1 : 0)));
                    if (best == 3) {
                        break;
                    }
                }

                points += best;
            }

            score.put(way, points * 10 / way.slots().size());
        }

        // Камнерез первым: ступенька или плита из одного камня, без лишнего (по мотивам Velcheor137/borya_ai Recipes.sort).
        known.sort(Comparator.<Way>comparingInt(score::get).reversed().thenComparingInt(way -> way.station() == Station.STONECUTTER ? 0 : way.smelt() ? 1 : 2));
        return known.subList(0, Math.min(WAYS, known.size()));
    }

    // Топливо печки на всю партию: уголь, древесный уголь, потом доски и брёвна из того, что останется.
    private boolean fuel(int heat, Set<Item> uses) {
        if (heat <= 0) {
            return true;
        }

        Map<Item, Integer> burns = AbstractFurnaceBlockEntity.getFuel();
        List<Item> fuels = new ArrayList<>(List.of(Items.COAL, Items.CHARCOAL));
        List<Item> wood = new ArrayList<>();
        for (Item item : this.pooled()) {
            ItemStack probe = new ItemStack(item);
            if (probe.is(ItemTags.PLANKS) || probe.is(ItemTags.LOGS_THAT_BURN)) {
                wood.add(item);
            }
        }

        wood.sort(Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString()));
        fuels.addAll(wood);
        int left = heat;
        for (Item fuel : fuels) {
            int burn = burns.getOrDefault(fuel, 0);
            while (left > 0 && burn > 0 && this.available(fuel) > 0 && this.take(fuel, 1) == 1) {
                left -= burn;
                uses.add(fuel);
            }
        }

        if (left <= 0) {
            return true;
        }

        if (!this.lenient) {
            return false;
        }

        this.missing.merge(Items.OAK_LOG, (left + Furnace.PLANK_BURNS - 1) / Furnace.PLANK_BURNS, Integer::sum);
        return true;
    }

    private Set<Item> pooled() {
        Set<Item> all = new HashSet<>(this.initial.keySet());
        all.addAll(this.produced.keySet());
        return all;
    }

    private Saved save() {
        return new Saved(new HashMap<>(this.initial), new HashMap<>(this.produced), new HashMap<>(this.taken), new LinkedHashMap<>(this.missing), this.steps.size());
    }

    private void restore(Saved saved) {
        this.initial = saved.initial();
        this.produced = saved.produced();
        this.taken = saved.taken();
        this.missing = saved.missing();
        while (this.steps.size() > saved.steps()) {
            this.steps.remove(this.steps.size() - 1);
        }
    }

    private record Saved(Map<Item, Integer> initial, Map<Item, Integer> produced, Map<Item, Integer> taken, Map<Item, Integer> missing, int steps) {
    }

    /** Откуда брать вещь, которой нет: дерево, добыча, поход в шахту или только попросить. */
    public enum Source {
        WOOD,
        MINE,
        TRIP,
        ASK
    }

    public static Source source(Item item) {
        ItemStack probe = new ItemStack(item);
        if (probe.is(ItemTags.LOGS)) {
            return Source.WOOD;
        } else if (CraftSupply.mineBlock(item) != null) {
            return Source.MINE;
        } else if (CraftSupply.tripGoal(item) != null) {
            return Source.TRIP;
        } else {
            return Source.ASK;
        }
    }
}
