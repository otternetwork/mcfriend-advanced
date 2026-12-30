package net.donila.friend.item;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import java.util.ArrayList;
import java.util.List;
import net.donila.friend.McFriend;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Reads the items the mod keeps in its own NBT. The game upgrades only the NBT it knows, so in a world from
 * Minecraft 1.20.1 our items still have the old form {id, Count, tag}. {@link ItemStack#parse} ignores the unknown
 * keys and would make one plain item of a whole enchanted stack, so the old form goes through the game's own item
 * upgrade first.
 */
public final class StoredItems {
    /** Data version of Minecraft 1.20.1, the only older version the mod saved items in. */
    private static final int OLD_FORM_VERSION = 3465;
    /** The most the item codec accepts in one stack; it silently reads a bigger count as 1. */
    private static final int MOST_IN_STACK = 99;
    /** Slots of a mob: vanilla keys, but the game's upgrade does not know our entity types and leaves them old. */
    private static final String[] EQUIPMENT = {"HandItems", "ArmorItems"};
    /** What Curios keeps for one slot type. */
    private static final String[] CURIO_STACKS = {"Stacks", "Cosmetics"};

    private StoredItems() {
    }

    /** The form of 1.20.1. An entry of only id and Count is old too: the new form writes "count". */
    static boolean isOldForm(CompoundTag stored) {
        return stored.contains("Count", Tag.TAG_ANY_NUMERIC)
            && !stored.contains("count")
            && !stored.contains("components");
    }

    /** The item, or an empty stack if it cannot be read whole: then the caller keeps the entry as it is. */
    public static ItemStack read(HolderLookup.Provider registries, CompoundTag stored) {
        if (stored.isEmpty()) {
            return ItemStack.EMPTY;
        }

        if (!isOldForm(stored)) {
            return ItemStack.parse(registries, stored).orElse(ItemStack.EMPTY);
        }

        int count = stored.getInt("Count");
        if (count < 1 || count > MOST_IN_STACK) {
            return ItemStack.EMPTY;
        }

        DataResult<ItemStack> result =
            ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), upgrade(stored));
        result.error().ifPresent(problem -> McFriend.LOGGER.warn(
            "Item from a 1.20.1 world read with a problem: {} - {}", stored.getString("id"), problem.message()));
        ItemStack stack = result.resultOrPartial().orElse(ItemStack.EMPTY);
        // Some of its data did not fit the new form: the item stays usable and carries all of its old tag along.
        if (!stack.isEmpty() && result.error().isPresent()) {
            CompoundTag oldTag = stored.getCompound("tag");
            CustomData.update(DataComponents.CUSTOM_DATA, stack, custom -> custom.merge(oldTag));
        }

        return stack;
    }

    /**
     * Whether an entry names an item at all, known or not. One that does but reads as an empty stack is an item of a
     * removed mod: it is kept as it is and written back. One that does not has nothing to keep.
     */
    public static boolean holdsItem(CompoundTag stored) {
        String id = stored.getString("id");
        if (id.isEmpty() || id.equals("minecraft:air")) {
            return false;
        }

        String countKey = stored.contains("count", Tag.TAG_ANY_NUMERIC) ? "count" : "Count";
        return !stored.contains(countKey, Tag.TAG_ANY_NUMERIC) || stored.getInt(countKey) > 0;
    }

    /** Items in hands and armor that cannot be read: vanilla code forgets them, so the caller keeps them. */
    public static List<CompoundTag> unreadEquipment(HolderLookup.Provider registries, CompoundTag entity) {
        List<CompoundTag> unread = new ArrayList<>();
        for (String key : EQUIPMENT) {
            ListTag slots = entity.getList(key, Tag.TAG_COMPOUND);
            for (int slot = 0; slot < slots.size(); slot++) {
                CompoundTag stored = slots.getCompound(slot);
                if (holdsItem(stored) && read(registries, stored).isEmpty()) {
                    unread.add(stored.copy());
                }
            }
        }

        return unread;
    }

    /**
     * Jewelry worn on 1.20.1, as it was saved. Curios kept it in the entity's Forge capabilities, which nobody reads on
     * 1.21.1: they are gone with the next save, so the caller takes each item once.
     */
    public static List<CompoundTag> oldCurios(CompoundTag entity) {
        List<CompoundTag> worn = new ArrayList<>();
        ListTag types = entity.getCompound("ForgeCaps").getCompound("curios:inventory")
            .getList("Curios", Tag.TAG_COMPOUND);
        for (int type = 0; type < types.size(); type++) {
            CompoundTag handler = types.getCompound(type).getCompound("StacksHandler");
            for (String key : CURIO_STACKS) {
                ListTag slots = handler.getCompound(key).getList("Items", Tag.TAG_COMPOUND);
                for (int slot = 0; slot < slots.size(); slot++) {
                    CompoundTag stored = slots.getCompound(slot);
                    if (isOldForm(stored) && holdsItem(stored)) {
                        CompoundTag item = stored.copy();
                        item.remove("Slot");
                        worn.add(item);
                    }
                }
            }
        }

        return worn;
    }

    /** An old entry in the new form. If the game's upgrade fails, id, count and the whole tag are carried over. */
    static CompoundTag upgrade(CompoundTag stored) {
        int currentVersion = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        try {
            Dynamic<Tag> old = new Dynamic<Tag>(NbtOps.INSTANCE, stored.copy());
            Tag upgraded = DataFixers.getDataFixer()
                .update(References.ITEM_STACK, old, OLD_FORM_VERSION, currentVersion).getValue();
            if (upgraded instanceof CompoundTag item && item.getInt("count") == stored.getInt("Count")) {
                return item;
            }
        } catch (RuntimeException problem) {
            McFriend.LOGGER.warn("The game could not upgrade an item from 1.20.1: {}", stored.getString("id"), problem);
        }

        CompoundTag item = new CompoundTag();
        item.putString("id", stored.getString("id"));
        item.putInt("count", stored.getInt("Count"));
        if (stored.contains("tag", Tag.TAG_COMPOUND)) {
            CompoundTag components = new CompoundTag();
            components.put("minecraft:custom_data", stored.getCompound("tag").copy());
            item.put("components", components);
        }

        return item;
    }

    /**
     * NBT of our entity for the vanilla code to read hands and armor from: old items in the new form, and those that
     * cannot be read as empty slots. The given NBT stays as it was, {@link #unreadEquipment} finds the latter in it.
     */
    public static CompoundTag withUpgradedEquipment(HolderLookup.Provider registries, CompoundTag entity) {
        CompoundTag upgraded = new CompoundTag();
        for (String key : entity.getAllKeys()) {
            upgraded.put(key, entity.get(key));
        }

        for (String key : EQUIPMENT) {
            if (!entity.contains(key, Tag.TAG_LIST)) {
                continue;
            }

            ListTag slots = entity.getList(key, Tag.TAG_COMPOUND).copy();
            for (int slot = 0; slot < slots.size(); slot++) {
                CompoundTag stored = slots.getCompound(slot);
                if (isOldForm(stored)) {
                    ItemStack stack = read(registries, stored);
                    slots.set(slot, stack.isEmpty() ? new CompoundTag() : stack.save(registries));
                }
            }

            upgraded.put(key, slots);
        }

        return upgraded;
    }
}
