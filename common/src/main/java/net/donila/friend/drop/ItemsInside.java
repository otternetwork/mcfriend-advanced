package net.donila.friend.drop;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

// Вещь, в которой лежат другие вещи. Такую Боря не выбрасывает никогда: ни чтобы освободить мешок, ни как мусор, -
// она уходит в сундук дома с остальным лишним или остаётся у него. Выброшенная пропала бы через 5 минут вместе со
// всем, что внутри.
// - Рюкзак Sophisticated Backpacks любого уровня, даже пустой: его содержимое живёт отдельно (сохранённые данные
//   мода по компоненту sophisticatedcore:storage_uuid), и без предмета до него уже не добраться. Улучшения мода
//   (*_upgrade) - не рюкзаки.
// - Шалкеровый ящик любого цвета, даже пустой.
// - Любой предмет с сохранённым содержимым: компонент minecraft:container с вещами (сундук, взятый с содержимым),
//   непустой minecraft:bundle_contents (мешочек), sophisticatedcore:storage_uuid (так ссылаются на своё содержимое
//   моды Sophisticated), contentsUuid или список Items в minecraft:custom_data и Items в minecraft:block_entity_data
//   (моды, которые держат содержимое в NBT, как в 1.20.1).
public final class ItemsInside {
    private static final String BACKPACKS = "sophisticatedbackpacks";
    private static final ResourceLocation STORAGE_UUID =
        ResourceLocation.fromNamespaceAndPath("sophisticatedcore", "storage_uuid");
    private static final String CONTENTS_UUID = "contentsUuid";
    private static final String ITEMS = "Items";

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

        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null && container.nonEmptyStream().findAny().isPresent()) {
            return true;
        }

        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty()) {
            return true;
        }

        DataComponentType<?> storageUuid = BuiltInRegistries.DATA_COMPONENT_TYPE.get(STORAGE_UUID);
        if (storageUuid != null && stack.has(storageUuid)) {
            return true;
        }

        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom != null && (custom.contains(CONTENTS_UUID) || custom.copyTag().contains(ITEMS, Tag.TAG_LIST))) {
            return true;
        }

        CustomData blockEntity = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return blockEntity != null && blockEntity.copyTag().contains(ITEMS, Tag.TAG_LIST);
    }

    private static boolean backpack(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id.getNamespace().equals(BACKPACKS) && (id.getPath().equals("backpack") || id.getPath().endsWith("_backpack"));
    }
}
