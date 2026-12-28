package net.donila.friend.module.recovery;

import java.util.ArrayList;
import java.util.List;
import net.donila.friend.McFriend;
import net.minecraft.world.item.ItemStack;

final class CorpseTransfer {
    private CorpseTransfer() {}

    /** Takes everything out of the body. Any failure puts it all back and is thrown on, so nothing is lost or doubled. */
    static List<ItemStack> take(RecoveryAdapter adapter, Object corpse) throws ReflectiveOperationException {
        return take(adapter.contents(corpse), () -> adapter.updateEquipment(corpse));
    }

    static List<ItemStack> take(List<List<ItemStack>> inventories, BodyUpdate update) throws ReflectiveOperationException {
        List<TakenSlot> taken = new ArrayList<>();
        List<ItemStack> items = new ArrayList<>();
        try {
            for (List<ItemStack> inventory : inventories) {
                for (int slot = 0; slot < inventory.size(); slot++) {
                    ItemStack original = inventory.get(slot);
                    if (original.isEmpty()) continue;
                    ItemStack item = original.copy();
                    inventory.set(slot, ItemStack.EMPTY);
                    taken.add(new TakenSlot(inventory, slot, original));
                    items.add(item);
                }
            }
            if (!taken.isEmpty()) update.run();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            try {
                for (TakenSlot change : taken) change.inventory().set(change.slot(), change.original());
                update.run();
            } catch (ReflectiveOperationException | RuntimeException rollback) {
                failure.addSuppressed(rollback);
                McFriend.LOGGER.error("Could not roll back a Corpse transfer", failure);
            }
            throw failure;
        }
        return items;
    }

    /** Shows the changed equipment on the body. */
    interface BodyUpdate {
        void run() throws ReflectiveOperationException;
    }

    private record TakenSlot(List<ItemStack> inventory, int slot, ItemStack original) {}
}
