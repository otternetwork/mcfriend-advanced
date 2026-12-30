package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A new tool is material only for a recipe that names it, and never for the furnace. */
class ToolIngredientTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void aRecipeThatNamesTheToolGetsIt() {
        // Dispenser, carrot on a stick.
        assertEquals(List.of(Items.BOW), CraftPlanner.options(Ingredient.of(Items.BOW), false));
        assertEquals(List.of(Items.FISHING_ROD), CraftPlanner.options(Ingredient.of(Items.FISHING_ROD), false));
    }

    @Test
    void toolsAndArmourAreNeverSmeltedDown() {
        // Iron nuggets from the furnace.
        Ingredient ironThings = Ingredient.of(Items.IRON_SWORD, Items.IRON_PICKAXE, Items.IRON_HELMET);
        assertTrue(CraftPlanner.options(ironThings, true).isEmpty());
        assertTrue(CraftPlanner.options(Ingredient.of(Items.IRON_SWORD), true).isEmpty());
        assertEquals(List.of(Items.RAW_IRON), CraftPlanner.options(Ingredient.of(Items.RAW_IRON), true));
    }

    @Test
    void fromAListOfThingsToolsAreLeftOut() {
        Ingredient list = Ingredient.of(Items.IRON_SWORD, Items.IRON_INGOT, Items.GOLD_INGOT);
        assertEquals(List.of(Items.GOLD_INGOT, Items.IRON_INGOT), CraftPlanner.options(list, false));
    }

    @Test
    void aPlaceForToolsOnlyTakesAnyOfThem() {
        // As a tag like c:tools/shear with the shears of two mods.
        Ingredient tools = Ingredient.of(Items.SHEARS, Items.FLINT_AND_STEEL);
        assertEquals(List.of(Items.FLINT_AND_STEEL, Items.SHEARS), CraftPlanner.options(tools, false));
        assertTrue(CraftPlanner.options(tools, true).isEmpty());
    }

    @Test
    void takingToolsApartIsNoWayToMakeAThing() {
        // Iron sword -> ingots, from mods and data packs.
        assertTrue(CraftPlanner.takesToolsApart(List.of(List.of(Items.IRON_SWORD)), Items.IRON_INGOT));
        assertTrue(CraftPlanner.takesToolsApart(List.of(List.of(Items.IRON_SWORD, Items.IRON_AXE)), Items.IRON_INGOT));
        // Dispenser: other ingredients too.
        assertFalse(CraftPlanner.takesToolsApart(List.of(List.of(Items.BOW), List.of(Items.COBBLESTONE)), Items.DISPENSER));
        assertFalse(CraftPlanner.takesToolsApart(List.of(List.of(Items.IRON_INGOT)), Items.IRON_NUGGET));
    }

    @Test
    void aToolMadeOfToolsStaysPossible() {
        // As a paxel of a mod; the output here only stands for something that wears out.
        List<List<Item>> tools = List.of(List.of(Items.IRON_PICKAXE), List.of(Items.IRON_AXE), List.of(Items.IRON_SHOVEL));
        assertFalse(CraftPlanner.takesToolsApart(tools, Items.DIAMOND_PICKAXE));
        assertTrue(CraftPlanner.takesToolsApart(tools, Items.IRON_BLOCK));
    }

    @Test
    void onlyANewToolIsMaterial() {
        assertTrue(CraftStock.plain(new ItemStack(Items.BOW)));
        ItemStack worn = new ItemStack(Items.BOW);
        worn.setDamageValue(1);
        assertFalse(CraftStock.plain(worn));
    }

    @Test
    void theOrderFindsTheNewBowInTheBagAndNotTheWornOne() {
        Container bag = new SimpleContainer(9);
        ItemStack worn = new ItemStack(Items.BOW);
        worn.setDamageValue(1);
        bag.setItem(0, worn);
        assertEquals(-1, CraftOrderTask.slotWith(bag, Items.BOW, Map.of()));
        bag.setItem(1, new ItemStack(Items.BOW));
        assertEquals(1, CraftOrderTask.slotWith(bag, Items.BOW, Map.of()));
    }
}
