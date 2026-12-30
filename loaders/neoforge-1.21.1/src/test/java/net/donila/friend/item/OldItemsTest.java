package net.donila.friend.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.donila.friend.GameBootstrap;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Items saved by the mod on Minecraft 1.20.1 and read on 1.21.1. */
class OldItemsTest {
    private static HolderLookup.Provider registries;

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
        registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static CompoundTag oldEntry(String id, int count) {
        CompoundTag stored = new CompoundTag();
        stored.putString("id", id);
        stored.putByte("Count", (byte)count);
        return stored;
    }

    private static CompoundTag namedPickaxe() {
        CompoundTag efficiency = new CompoundTag();
        efficiency.putString("id", "minecraft:efficiency");
        efficiency.putShort("lvl", (short)4);
        ListTag enchantments = new ListTag();
        enchantments.add(efficiency);
        CompoundTag display = new CompoundTag();
        display.putString("Name", "{\"text\":\"Old friend\"}");
        CompoundTag tag = new CompoundTag();
        tag.putInt("Damage", 17);
        tag.put("Enchantments", enchantments);
        tag.put("display", display);
        CompoundTag stored = oldEntry("minecraft:iron_pickaxe", 1);
        stored.put("tag", tag);
        return stored;
    }

    @Test
    void theOldFormIsToldFromTheNewOne() {
        assertTrue(StoredItems.isOldForm(oldEntry("minecraft:bread", 1)));
        assertTrue(StoredItems.isOldForm(namedPickaxe()));
        CompoundTag withoutCount = new CompoundTag();
        withoutCount.putString("id", "minecraft:bread");
        assertFalse(StoredItems.isOldForm(withoutCount));
        assertFalse(StoredItems.isOldForm(new CompoundTag()));
        assertFalse(StoredItems.isOldForm((CompoundTag)new ItemStack(Items.BREAD, 5).save(registries)));
    }

    @Test
    void aWholeOldStackComesBack() {
        ItemStack stack = StoredItems.read(registries, oldEntry("minecraft:diamond", 64));
        assertTrue(stack.is(Items.DIAMOND));
        assertEquals(64, stack.getCount());
    }

    @Test
    void damageNameAndEnchantmentsAreCarriedOver() {
        CompoundTag stored = namedPickaxe();
        CompoundTag components = StoredItems.upgrade(stored).getCompound("components");
        CompoundTag levels = components.getCompound("minecraft:enchantments").getCompound("levels");
        assertEquals(4, levels.getInt("minecraft:efficiency"));
        assertEquals(17, components.getInt("minecraft:damage"));
        assertTrue(components.getString("minecraft:custom_name").contains("Old friend"));
        assertEquals(namedPickaxe(), stored);
    }

    /** Enchantments are in a data pack since 1.21, so this one reads with the game's built-in data registries. */
    @Test
    void anEnchantedWornNamedToolIsReadWhole() {
        HolderLookup.Provider withEnchantments = VanillaRegistries.createLookup();
        ItemStack stack = StoredItems.read(withEnchantments, namedPickaxe());
        assertTrue(stack.is(Items.IRON_PICKAXE));
        assertEquals(17, stack.getDamageValue());
        assertEquals("Old friend", stack.getHoverName().getString());
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        assertEquals(1, enchantments.size());
        assertEquals(4, enchantments.getLevel(
            withEnchantments.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY)));
        // Read whole: nothing had to be carried along as the old tag.
        assertFalse(stack.has(DataComponents.CUSTOM_DATA));

        CompoundTag newForm = (CompoundTag)stack.save(withEnchantments);
        assertTrue(ItemStack.matches(stack, StoredItems.read(withEnchantments, newForm)));
    }

    @Test
    void contentsOfAnOldShulkerBoxComeBack() {
        CompoundTag inside = oldEntry("minecraft:diamond", 40);
        inside.putByte("Slot", (byte)0);
        ListTag items = new ListTag();
        items.add(inside);
        CompoundTag box = new CompoundTag();
        box.putString("id", "minecraft:shulker_box");
        box.put("Items", items);
        CompoundTag tag = new CompoundTag();
        tag.put("BlockEntityTag", box);
        CompoundTag stored = oldEntry("minecraft:shulker_box", 1);
        stored.put("tag", tag);

        ItemStack stack = StoredItems.read(registries, stored);
        ItemContainerContents contents = stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        assertTrue(contents.copyOne().is(Items.DIAMOND));
        assertEquals(40, contents.copyOne().getCount());
    }

    @Test
    void renamedItemsAreFound() {
        assertTrue(StoredItems.read(registries, oldEntry("minecraft:scute", 3)).is(Items.TURTLE_SCUTE));
    }

    @Test
    void anItemOfAModKeepsItsIdCountAndTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("charge", 250);
        CompoundTag stored = oldEntry("somemod:gadget", 12);
        stored.put("tag", tag);
        CompoundTag upgraded = StoredItems.upgrade(stored);
        assertEquals("somemod:gadget", upgraded.getString("id"));
        assertEquals(12, upgraded.getInt("count"));
        assertEquals(tag, upgraded.getCompound("components").getCompound("minecraft:custom_data"));
        // The mod is not here: the item is not read, so its owner keeps the entry.
        assertTrue(StoredItems.read(registries, stored).isEmpty());
    }

    @Test
    void aCountTheNewFormCannotHoldIsNotReadAsOne() {
        assertTrue(StoredItems.read(registries, oldEntry("minecraft:diamond", 120)).isEmpty());
        assertTrue(StoredItems.read(registries, oldEntry("minecraft:diamond", 0)).isEmpty());
    }

    @Test
    void newItemsPassUntouched() {
        ItemStack before = new ItemStack(Items.IRON_PICKAXE);
        before.setDamageValue(9);
        ItemStack after = StoredItems.read(registries, (CompoundTag)before.save(registries));
        assertTrue(ItemStack.matches(before, after));
    }

    @Test
    void vanillaCodeGetsHandsAndArmorInTheNewForm() {
        CompoundTag boots = (CompoundTag)new ItemStack(Items.IRON_BOOTS).save(registries);
        ListTag armor = new ListTag();
        armor.add(boots.copy());
        armor.add(new CompoundTag());
        ListTag hands = new ListTag();
        hands.add(oldEntry("minecraft:torch", 32));
        hands.add(oldEntry("minecraft:diamond", 120));
        CompoundTag entity = new CompoundTag();
        entity.put("HandItems", hands);
        entity.put("ArmorItems", armor);
        entity.put("Tags", StringTag.valueOf("untouched"));
        CompoundTag before = entity.copy();

        CompoundTag upgraded = StoredItems.withUpgradedEquipment(registries, entity);
        ListTag newHands = upgraded.getList("HandItems", Tag.TAG_COMPOUND);
        assertEquals(32, newHands.getCompound(0).getInt("count"));
        assertTrue(newHands.getCompound(1).isEmpty());
        assertEquals(armor, upgraded.getList("ArmorItems", Tag.TAG_COMPOUND));
        assertEquals("untouched", upgraded.getString("Tags"));

        // The 120 diamonds fit no stack of the new form: the caller finds them in the NBT it has.
        assertEquals(before, entity);
        assertEquals(List.of(hands.getCompound(1)), StoredItems.unreadEquipment(registries, entity));
    }
}
