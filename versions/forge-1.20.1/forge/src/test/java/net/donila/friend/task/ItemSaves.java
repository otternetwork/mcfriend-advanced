package net.donila.friend.task;

import java.util.List;
import net.donila.friend.diary.DiaryBook;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** 1.20.1: loading and saving items need no registry lookup. */
public final class ItemSaves {
    private ItemSaves() {
    }

    public static CompoundTag save(ItemStack stack) {
        return stack.save(new CompoundTag());
    }

    static CompoundTag save(Rescue rescue) {
        CompoundTag tag = new CompoundTag();
        rescue.save(tag);
        return tag;
    }

    static void load(Rescue rescue, CompoundTag tag) {
        rescue.load(tag);
    }

    static CompoundTag save(Life life) {
        CompoundTag tag = new CompoundTag();
        life.save(tag);
        return tag;
    }

    static void load(Life life, CompoundTag tag) {
        life.load(tag);
    }

    static CompoundTag save(DiaryBook diary) {
        CompoundTag tag = new CompoundTag();
        diary.save(tag);
        return tag;
    }

    static void load(DiaryBook diary, CompoundTag tag) {
        diary.load(tag);
    }

    static List<ItemStack> takeBooks(DiaryBook diary) {
        return diary.takeBooks();
    }

    static void unpack(Tools tools) {
        tools.unpackSaved();
    }
}
