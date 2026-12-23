package net.donila.friend.drop;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;

// Вещь, в которой лежат другие вещи. Такую Боря не выбрасывает никогда: ни чтобы освободить мешок, ни как мусор, -
// она уходит в сундук дома с остальным лишним или остаётся у него. Выброшенная пропала бы через 5 минут вместе со
// всем, что внутри.
// - Рюкзак Sophisticated Backpacks любого уровня, даже пустой: его содержимое живёт отдельно (сохранённые данные
//   мода по contentsUuid), и без предмета до него уже не добраться. Улучшения мода (*_upgrade) - не рюкзаки.
// - Шалкеровый ящик любого цвета, даже пустой.
// - Любой предмет с сохранённым содержимым: блок-предмет с BlockEntityTag.Items (сундук, взятый с содержимым),
//   мешочек и подобное с Items, предмет с contentsUuid (так ссылаются на своё содержимое моды Sophisticated).
public final class ItemsInside {
    private static final String BACKPACKS = "sophisticatedbackpacks";
    private static final String CONTENTS_UUID = "contentsUuid";
    private static final String ITEMS = "Items";
    private static final String BLOCK_ENTITY = "BlockEntityTag";

    private ItemsInside() {
    }

    public static boolean holds(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }

        if (backpack(stack)
            || stack.getItem() instanceof BlockItem block && block.getBlock() instanceof ShulkerBoxBlock) {
            return true;
        }

        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return false;
        }

        if (tag.contains(CONTENTS_UUID) || tag.contains(ITEMS, Tag.TAG_LIST)) {
            return true;
        }

        return tag.contains(BLOCK_ENTITY, Tag.TAG_COMPOUND) && tag.getCompound(BLOCK_ENTITY).contains(ITEMS, Tag.TAG_LIST);
    }

    private static boolean backpack(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id.getNamespace().equals(BACKPACKS) && (id.getPath().equals("backpack") || id.getPath().endsWith("_backpack"));
    }
}
