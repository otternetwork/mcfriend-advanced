package net.donila.friend.task;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.donila.friend.box.Box;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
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
            if (entity instanceof RandomizableContainerBlockEntity loot && loot.getLootTable() != null) {
                continue;
            }

            found.add(where);
        }

        return found;
    }

    /**
     * Вещи без NBT в клетках запаса ({@link #stockSlots}; инструменты в своих клетках - не запас); из unworn - и
     * неношеные.
     */
    static Map<Item, Integer> bag(BoryaEntity who, Set<Item> unworn) {
        Map<Item, Integer> counts = new HashMap<>();
        Container sack = who.bag();
        for (int i : stockSlots(sack)) {
            ItemStack stack = sack.getItem(i);
            if (material(stack, unworn)) {
                counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }

        return counts;
    }

    /**
     * Клетки мешка, из которых заказ берёт: общие, потом ячейки для блоков. Булыжник и земля, которые уже лежали в
     * ячейках для блоков, - тоже запас: иначе заказ ждал бы булыжник, который Боря носит. Сделанное по-прежнему
     * ложится только в общие клетки ({@code CraftOrderTask.intoBag}).
     */
    static List<Integer> stockSlots(Container sack) {
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < Math.min(BoryaSack.USUALLY2, sack.getContainerSize()); i++) {
            slots.add(i);
        }

        if (sack instanceof BoryaSack) {
            for (int i : BoryaSack.BLOCK) {
                slots.add(i);
            }
        }

        return slots;
    }

    static Map<Item, Integer> stored(ServerLevel world3, List<BlockPos> storages, Set<Item> unworn) {
        Map<Item, Integer> counts = new HashMap<>();
        for (BlockPos where : storages) {
            Container box = Box.at(world3, where);
            if (box == null) {
                continue;
            }

            for (int i = 0; i < box.getContainerSize(); i++) {
                ItemStack stack = box.getItem(i);
                if (material(stack, unworn)) {
                    counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            }
        }

        return counts;
    }

    /** Ближнее хранилище, где есть эта вещь. */
    static BlockPos with(ServerLevel world3, List<BlockPos> storages, Item item, Set<Item> unworn) {
        for (BlockPos where : storages) {
            Container box = Box.at(world3, where);
            if (box != null && Box.has(box, stack -> material(stack, unworn) && stack.is(item))) {
                return where;
            }
        }

        return null;
    }

    static boolean plain(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty();
    }

    /** Годится в дело: без NBT, а из unworn - и неношеная (после загрузки мира у инструмента всегда Damage:0). */
    static boolean material(ItemStack stack, Set<Item> unworn) {
        return plain(stack) || unworn.contains(stack.getItem()) && unworn(stack);
    }

    /** Ни починок, ни чар, ни имени, ни износа: из изменённых компонентов только damage 0. */
    static boolean unworn(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }

        DataComponentPatch patch = stack.getComponentsPatch();
        if (patch.isEmpty()) {
            return true;
        }

        Optional<? extends Integer> damage = patch.get(DataComponents.DAMAGE);
        return patch.size() == 1 && damage != null && damage.isPresent() && damage.get() == 0;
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
