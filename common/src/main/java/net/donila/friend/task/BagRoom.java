package net.donila.friend.task;

import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * Сколько из stack положит Box.fit в into, ничего не меняя: те же слоты, те же пределы. В 1.20.1 это {@code Box.room};
 * в 1.21.1 он приходит с port/1.21.1-storage, а до его слияния - здесь (рыбалка, готовка, заказ на вещь).
 */
final class BagRoom {
    private BagRoom() {
    }

    static int of(Container into, ItemStack stack) {
        int room = 0;

        for (int slot = 0; slot < into.getContainerSize() && room < stack.getCount(); slot++) {
            ItemStack there = into.getItem(slot);
            if (!there.isEmpty() && ItemStack.isSameItemSameComponents(there, stack)) {
                room += Math.max(0, Math.min(there.getMaxStackSize(), into.getMaxStackSize()) - there.getCount());
            }
        }

        for (int slot = 0; slot < into.getContainerSize() && room < stack.getCount(); slot++) {
            if (into.getItem(slot).isEmpty() && into.canPlaceItem(slot, stack.copyWithCount(1))) {
                room += Math.min(stack.getMaxStackSize(), into.getMaxStackSize());
            }
        }

        return Math.min(room, stack.getCount());
    }
}
