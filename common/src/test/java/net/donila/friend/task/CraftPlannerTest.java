package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.donila.friend.GameBootstrap;
import net.donila.friend.task.CraftPlanner.Plan;
import net.donila.friend.task.CraftPlanner.Station;
import net.donila.friend.task.CraftPlanner.Way;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Batch arithmetic on a small hand-made recipe book, with vanilla numbers. */
class CraftPlannerTest {
    private static final Map<Item, List<Way>> RECIPES = new HashMap<>();

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
        RECIPES.clear();
        craft(Items.OAK_PLANKS, 4, 1, 1, Items.OAK_LOG);
        craft(Items.STICK, 4, 1, 2, Items.OAK_PLANKS, Items.OAK_PLANKS);
        craft(Items.CRAFTING_TABLE, 1, 2, 2, Items.OAK_PLANKS, Items.OAK_PLANKS, Items.OAK_PLANKS, Items.OAK_PLANKS);
        craft(Items.LADDER, 3, 3, 3, same(Items.STICK, 7));
        craft(Items.DIAMOND_BLOCK, 1, 3, 3, same(Items.DIAMOND, 9));
        craft(Items.DIAMOND, 9, 1, 1, Items.DIAMOND_BLOCK);
        add(Items.IRON_INGOT, 1, 1, 1, Station.FURNACE, 200, Items.RAW_IRON);
    }

    private static Item[] same(Item item, int howMany) {
        Item[] inputs = new Item[howMany];
        Arrays.fill(inputs, item);
        return inputs;
    }

    private static void craft(Item output, int made, int width, int height, Item... inputs) {
        add(output, made, width, height, Station.CRAFT, 0, inputs);
    }

    private static void add(Item output, int made, int width, int height, Station station, int cook, Item... inputs) {
        List<List<Item>> slots = new ArrayList<>();
        List<Integer> cells = new ArrayList<>();
        for (Item input : inputs) {
            cells.add(slots.size());
            slots.add(List.of(input));
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(output);
        Way way = new Way(id, output, made, slots, cells, width, height, true, station, cook);
        RECIPES.computeIfAbsent(output, item -> new ArrayList<>()).add(way);
    }

    private static Plan plan(Item target, int count, Map<Item, Integer> bag, Map<Item, Integer> stored) {
        return new CraftPlanner(RECIPES, bag, stored, true, true).plan(target, count);
    }

    private static int times(Plan plan, Item output) {
        return plan.steps().stream()
            .filter(step -> step.way().output() == output)
            .mapToInt(CraftPlanner.Step::times)
            .sum();
    }

    @Test
    void batchIsRoundedUpToWholeCrafts() {
        Plan plan = plan(Items.STICK, 5, Map.of(Items.OAK_PLANKS, 4), Map.of());
        assertTrue(plan.complete());
        assertEquals(2, times(plan, Items.STICK));
        assertEquals(8, plan.made());
    }

    @Test
    void missingIntermediateIsMadeFirst() {
        // 7 ladders: 3 crafts, 21 sticks: 6 crafts, 12 planks: 3 logs.
        Plan plan = plan(Items.LADDER, 7, Map.of(Items.OAK_LOG, 3), Map.of());
        assertTrue(plan.complete());
        assertEquals(3, times(plan, Items.LADDER));
        assertEquals(6, times(plan, Items.STICK));
        assertEquals(3, times(plan, Items.OAK_PLANKS));
        assertEquals(9, plan.made());
        assertEquals(Items.LADDER, plan.steps().get(plan.steps().size() - 1).way().output());
    }

    @Test
    void chestsGiveOnlyWhatTheBagLacks() {
        Plan plan = plan(Items.OAK_PLANKS, 12, Map.of(Items.OAK_LOG, 1), Map.of(Items.OAK_LOG, 10));
        assertTrue(plan.complete());
        assertEquals(Map.of(Items.OAK_LOG, 2), plan.fetch());
    }

    @Test
    void orderedThingInStockIsNotCountedAsMade() {
        Plan plan = plan(Items.STICK, 4, Map.of(Items.STICK, 64, Items.OAK_PLANKS, 2), Map.of());
        assertTrue(plan.complete());
        assertEquals(4, plan.made());
        assertEquals(1, times(plan, Items.STICK));
    }

    @Test
    void shortageIsExactAndRecipeLoopEnds() {
        Plan plan = plan(Items.DIAMOND_BLOCK, 1, Map.of(Items.DIAMOND, 1), Map.of(Items.DIAMOND, 3));
        assertFalse(plan.complete());
        assertEquals(Map.of(Items.DIAMOND, 5), plan.missing());
    }

    @Test
    void ownCraftingTableIsPaidFromTheSameStock() {
        // 3 ladders take 7 sticks (in the bag); the table of his own takes 4 planks.
        Map<Item, Integer> bag = Map.of(Items.STICK, 7, Items.OAK_LOG, 1);
        Plan plan = new CraftPlanner(RECIPES, bag, Map.of(), false, true).plan(Items.LADDER, 3);
        assertTrue(plan.complete());
        assertTrue(plan.table());
        assertEquals(1, times(plan, Items.CRAFTING_TABLE));
        assertEquals(1, times(plan, Items.OAK_PLANKS));
    }

    @Test
    void slabsAreMadeFromLogsWhenThePlanksInStockAreUsedUp() {
        // Played: barrel x2 with 82 logs and 2 planks asked for acacia. Leftovers of another wood did the same.
        Map<Item, List<Way>> recipes = woods();
        for (Item spareKind : List.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS, Items.ACACIA_PLANKS)) {
            for (int count = 1; count <= 8; count++) {
                for (int spare = 0; spare <= 7; spare++) {
                    Map<Item, Integer> stored = Map.of(Items.OAK_LOG, 82, spareKind, spare);
                    Plan plan = new CraftPlanner(recipes, Map.of(), stored, true, true).plan(Items.BARREL, count);
                    assertTrue(plan.complete(), count + " barrels, " + spare + " " + spareKind + ": missing " + plan.missing());
                    assertEquals(count, times(plan, Items.BARREL));
                }
            }
        }
    }

    @Test
    void shortageStillAsksForTheCommonWood() {
        Plan plan = new CraftPlanner(woods(), Map.of(), Map.of(Items.BAMBOO, 8), true, true).plan(Items.CHEST, 1);
        assertFalse(plan.complete());
        assertTrue(Set.of(Items.OAK_LOG, Items.OAK_PLANKS).containsAll(plan.missing().keySet()), "missing " + plan.missing());
    }

    @Test
    void hugeTagsDoNotSlowThePlanDown() {
        // Every one of 300 things is made from any of the 300 others: nothing in stock helps.
        List<Item> many = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR && item != Items.BARREL).limit(300).toList();
        Map<Item, List<Way>> recipes = new HashMap<>();
        many.forEach(item -> put(recipes, item, 1, List.of(many, many, many)));
        put(recipes, Items.BARREL, 1, List.of(many, many, many, many, many, many, many, many));
        long start = System.nanoTime();
        new CraftPlanner(recipes, Map.of(), Map.of(), true, true).plan(Items.BARREL, 1);
        long tookMs = (System.nanoTime() - start) / 1_000_000L;
        System.out.println("CraftPlanner, tags of 300 things: " + tookMs + " ms");
        assertTrue(tookMs < 5000L, "took " + tookMs + " ms");
    }

    /** Six woods, one more than the planner tries: planks from logs (bamboo from 9 bamboo), slabs from planks. */
    private static Map<Item, List<Way>> woods() {
        Map<Item, List<Way>> recipes = new HashMap<>();
        List<Item> logs = List.of(Items.ACACIA_LOG, Items.BAMBOO_BLOCK, Items.BIRCH_LOG, Items.CHERRY_LOG, Items.DARK_OAK_LOG, Items.OAK_LOG);
        List<Item> planks = List.of(Items.ACACIA_PLANKS, Items.BAMBOO_PLANKS, Items.BIRCH_PLANKS, Items.CHERRY_PLANKS,
            Items.DARK_OAK_PLANKS, Items.OAK_PLANKS);
        List<Item> slabs = List.of(Items.ACACIA_SLAB, Items.BAMBOO_SLAB, Items.BIRCH_SLAB, Items.CHERRY_SLAB, Items.DARK_OAK_SLAB, Items.OAK_SLAB);
        for (int kind = 0; kind < logs.size(); kind++) {
            List<Item> plank = List.of(planks.get(kind));
            put(recipes, planks.get(kind), 4, List.of(List.of(logs.get(kind))));
            put(recipes, slabs.get(kind), 6, List.of(plank, plank, plank));
        }
        put(recipes, Items.BAMBOO_BLOCK, 1, java.util.Collections.nCopies(9, List.of(Items.BAMBOO)));
        put(recipes, Items.CHEST, 1, java.util.Collections.nCopies(8, planks));
        put(recipes, Items.BARREL, 1, List.of(planks, slabs, planks, planks, planks, planks, slabs, planks));
        return recipes;
    }

    private static void put(Map<Item, List<Way>> recipes, Item output, int made, List<List<Item>> slots) {
        List<Integer> cells = new ArrayList<>();
        for (int cell = 0; cell < slots.size(); cell++) {
            cells.add(cell);
        }
        recipes.put(output, List.of(new Way(BuiltInRegistries.ITEM.getKey(output), output, made, slots, cells, 3, 3, true, Station.CRAFT, 0)));
    }

    @Test
    void oneCoalSmeltsEightAndNoMore() {
        Plan eight = plan(Items.IRON_INGOT, 8, Map.of(Items.RAW_IRON, 9, Items.COAL, 1), Map.of());
        assertTrue(eight.complete());
        assertEquals(1600, eight.heat());
        Plan nine = plan(Items.IRON_INGOT, 9, Map.of(Items.RAW_IRON, 9, Items.COAL, 1), Map.of());
        assertFalse(nine.complete());
        assertEquals(1, nine.missing().size(), "only fuel is missing: " + nine.missing());
    }
}
