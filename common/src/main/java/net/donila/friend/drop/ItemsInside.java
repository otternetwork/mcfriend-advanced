package net.donila.friend.drop;

import net.donila.friend.McFriend;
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
// - Рюкзак Traveler's Backpack любого вида, даже пустой (travelersBackpack): его вещи, инструменты, улучшения и баки
//   лежат в компонентах самого предмета (travelersbackpack:backpack_container, tools_container...), выброшенный -
//   пропал бы со всем этим.
// - Шалкеровый ящик любого цвета, даже пустой.
// - Любой предмет с сохранённым содержимым: компонент minecraft:container с вещами (сундук, взятый с содержимым),
//   непустой minecraft:bundle_contents (мешочек), sophisticatedcore:storage_uuid (так ссылаются на своё содержимое
//   моды Sophisticated), contentsUuid или список Items в minecraft:custom_data и Items в minecraft:block_entity_data
//   (моды, которые держат содержимое в NBT, как в 1.20.1).
public final class ItemsInside {
    private static final String BACKPACKS = "sophisticatedbackpacks";
    private static final String TRAVELERS = "travelersbackpack";
    // Класс рюкзака Traveler's Backpack: items на Forge и NeoForge, item на Fabric 1.21.1.
    private static final String[] TRAVELERS_ITEM = {
        "com.tiviacz.travelersbackpack.items.TravelersBackpackItem",
        "com.tiviacz.travelersbackpack.item.TravelersBackpackItem"
    };
    private static final ResourceLocation STORAGE_UUID =
        ResourceLocation.fromNamespaceAndPath("sophisticatedcore", "storage_uuid");
    private static final String CONTENTS_UUID = "contentsUuid";
    private static final String ITEMS = "Items";
    private static Class<?> travelersItem;
    private static boolean travelersLooked;

    private ItemsInside() {
    }

    public static boolean holds(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }

        if (backpack(stack) || travelersBackpack(stack)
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

    // Рюкзак Traveler's Backpack (предмет TravelersBackpackItem: standard, diamond, cow...), а не его улучшение,
    // спальник, шланг или бак. Класса нет (мод его переименовал) - рюкзаком считается любая вещь мода: оставить у
    // себя лишнее улучшение не беда, выбросить рюкзак со всем, что в нём, - беда.
    public static boolean travelersBackpack(ItemStack stack) {
        if (stack == null || stack.isEmpty()
            || !BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(TRAVELERS)) {
            return false;
        }

        Class<?> backpack = travelersItem();
        return backpack == null || backpack.isInstance(stack.getItem());
    }

    private static Class<?> travelersItem() {
        if (!travelersLooked) {
            for (String name : TRAVELERS_ITEM) {
                try {
                    travelersItem = Class.forName(name, false, ItemsInside.class.getClassLoader());
                    break;
                } catch (ClassNotFoundException | LinkageError absent) {
                    // Другой загрузчик или другая версия мода: следующее имя.
                }
            }

            travelersLooked = true;
            if (travelersItem == null) {
                McFriend.LOGGER.warn("Traveler's Backpack without TravelersBackpackItem: every item of the mod is kept");
            }
        }

        return travelersItem;
    }
}
