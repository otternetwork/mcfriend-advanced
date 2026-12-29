package net.donila.friend.item;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/** Reads the items the mod keeps in its own NBT. In 1.21.1 it also upgrades the items of a 1.20.1 world. */
public final class StoredItems {
    /** Slots of a mob, vanilla keys. */
    private static final String[] EQUIPMENT = {"HandItems", "ArmorItems"};

    private StoredItems() {
    }

    /** The item, or an empty stack if it cannot be read: then the caller keeps the entry as it is. */
    public static ItemStack read(CompoundTag stored) {
        return ItemStack.of(stored);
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
    public static List<CompoundTag> unreadEquipment(CompoundTag entity) {
        List<CompoundTag> unread = new ArrayList<>();
        for (String key : EQUIPMENT) {
            ListTag slots = entity.getList(key, Tag.TAG_COMPOUND);
            for (int slot = 0; slot < slots.size(); slot++) {
                CompoundTag stored = slots.getCompound(slot);
                if (holdsItem(stored) && read(stored).isEmpty()) {
                    unread.add(stored.copy());
                }
            }
        }

        return unread;
    }
}
