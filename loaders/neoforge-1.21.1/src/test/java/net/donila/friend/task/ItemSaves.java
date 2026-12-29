package net.donila.friend.task;

import java.util.List;
import net.donila.friend.diary.DiaryBook;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** 1.21.1: loading and saving items take a registry lookup. */
public final class ItemSaves {
    private ItemSaves() {
    }

    private static HolderLookup.Provider registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    public static CompoundTag save(ItemStack stack) {
        return (CompoundTag)stack.save(registries());
    }

    static CompoundTag save(Rescue rescue) {
        CompoundTag tag = new CompoundTag();
        rescue.save(tag, registries());
        return tag;
    }

    static void load(Rescue rescue, CompoundTag tag) {
        rescue.load(tag, registries());
    }

    static CompoundTag save(Life life) {
        CompoundTag tag = new CompoundTag();
        life.save(tag, registries());
        return tag;
    }

    static void load(Life life, CompoundTag tag) {
        life.load(tag, registries());
    }

    static CompoundTag save(DiaryBook diary) {
        CompoundTag tag = new CompoundTag();
        diary.save(tag, registries());
        return tag;
    }

    static void load(DiaryBook diary, CompoundTag tag) {
        diary.load(tag, registries());
    }

    static List<ItemStack> takeBooks(DiaryBook diary) {
        return diary.takeBooks(registries());
    }

    static void unpack(Tools tools) {
        tools.unpackSaved(registries());
    }
}
