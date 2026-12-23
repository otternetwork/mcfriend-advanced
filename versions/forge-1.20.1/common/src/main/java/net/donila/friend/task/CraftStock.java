package net.donila.friend.task;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.donila.friend.box.Box;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/**
 * Запас для заказа: что лежит в мешке и в хранилищах дома. Только чтение - взять он подойдёт сам и перед переносом
 * проверит сундук ещё раз. Какие хранилища годятся, решается здесь и только здесь (сюда же встанут приоритеты
 * хранилищ, когда они будут): только дом ({@link WoodenThings#chestHome}: сундуки, бочки, большие контейнеры
 * внутри дома, без ловушек, замков и шалкеров), без дома - только мешок; сундук с неразыгранной добычей
 * (LootTable) - не наш. Хранилища модов без Container (ящики, поставленные рюкзаки) заказ пока не трогает.
 */
final class CraftStock {
    private CraftStock() {
    }

    /** Хранилища дома, откуда заказ может брать, ближние первыми; у двойного сундука - одна половина. */
    static List<BlockPos> storages(BoryaEntity who, ServerLevel world3) {
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos where : WoodenThings.chestHome(who, world3)) {
            BlockState state = world3.getBlockState(where);
            if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) == ChestType.RIGHT) {
                // Вторая половина двойного сундука: Box.at у обеих половин - один и тот же сундук.
                continue;
            }

            BlockEntity entity = world3.getBlockEntity(where);
            if (entity instanceof RandomizableContainerBlockEntity && entity.saveWithoutMetadata().contains("LootTable", 8)) {
                continue;
            }

            found.add(where);
        }

        return found;
    }

    /** Вещи без NBT в общих клетках мешка (инструменты в своих клетках - не запас). */
    static Map<Item, Integer> bag(BoryaEntity who) {
        Map<Item, Integer> counts = new HashMap<>();
        Container sack = who.bag();
        for (int i = 0; i < Math.min(BoryaSack.USUALLY2, sack.getContainerSize()); i++) {
            ItemStack stack = sack.getItem(i);
            if (plain(stack)) {
                counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }

        return counts;
    }

    static Map<Item, Integer> stored(ServerLevel world3, List<BlockPos> storages) {
        Map<Item, Integer> counts = new HashMap<>();
        for (BlockPos where : storages) {
            Container box = Box.at(world3, where);
            if (box == null) {
                continue;
            }

            for (int i = 0; i < box.getContainerSize(); i++) {
                ItemStack stack = box.getItem(i);
                if (plain(stack)) {
                    counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            }
        }

        return counts;
    }

    /** Ближнее хранилище, где есть эта вещь. */
    static BlockPos with(ServerLevel world3, List<BlockPos> storages, Item item) {
        for (BlockPos where : storages) {
            Container box = Box.at(world3, where);
            if (box != null && Box.has(box, stack -> plain(stack) && stack.is(item))) {
                return where;
            }
        }

        return null;
    }

    static boolean plain(ItemStack stack) {
        return !stack.isEmpty() && !stack.hasTag();
    }

    /** Свободные общие клетки мешка. */
    static int freeSlots(BoryaEntity who) {
        Container sack = who.bag();
        int free = 0;
        for (int i = 0; i < Math.min(BoryaSack.USUALLY2, sack.getContainerSize()); i++) {
            if (BoryaSack.availableSlot(i) && sack.getItem(i).isEmpty()) {
                free++;
            }
        }

        return free;
    }
}
