package net.donila.friend.fabric;

import java.util.ArrayList;
import java.util.List;
import net.donila.friend.box.ItemSlots;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fabric Transfer API item storage of a block ({@code ItemStorage.SIDED}, null side: the whole inventory), seen
 * through the loader-neutral {@link ItemSlots}.
 *
 * <p>A {@link SlottedStorage} gives its own slots. Any other storage is read as the views it lists at lookup time;
 * a view that is not a {@link SingleSlotStorage} can be looked at and taken from, but nothing is inserted into it.
 * Simulation is an outer transaction that is closed without commit, a real transfer is the same transaction
 * committed. While somebody else's transaction is open on this thread nothing is moved: Borya's own inventory is
 * not part of that transaction, so a later abort would duplicate or lose items. Every call goes to the mod's own
 * storage, so its limits, locks and filters stay in charge; the storage is looked up again for every {@link #of}.
 */
public final class FabricItemSlots implements ItemSlots {

    private static final Logger LOGGER = LoggerFactory.getLogger("mcfriend");
    private static boolean warned;

    private final Storage<ItemVariant> storage;
    private final List<StorageView<ItemVariant>> views;

    private FabricItemSlots(Storage<ItemVariant> storage, List<StorageView<ItemVariant>> views) {
        this.storage = storage;
        this.views = views;
    }

    static void install() {
        ItemSlots.install(FabricItemSlots::of);
    }

    public static ItemSlots of(BlockEntity entity) {
        Level level = entity.getLevel();
        if (level == null || Transaction.isOpen()) {
            return null;
        }

        try {
            Storage<ItemVariant> storage = ItemStorage.SIDED.find(level, entity.getBlockPos(), entity.getBlockState(),
                entity, null);
            if (storage == null) {
                return null;
            }

            List<StorageView<ItemVariant>> views = new ArrayList<>();
            if (storage instanceof SlottedStorage<ItemVariant> slotted) {
                for (int slot = 0; slot < slotted.getSlotCount(); slot++) {
                    views.add(slotted.getSlot(slot));
                }
            } else {
                for (StorageView<ItemVariant> view : storage) {
                    views.add(view);
                }
            }

            return new FabricItemSlots(storage, views);
        } catch (RuntimeException error) {
            // A broken storage of one mod must not stop Borya's chest search; it simply is no storage.
            if (!warned) {
                warned = true;
                LOGGER.warn("item storage of {} at {} failed; such blocks are not used as storage",
                    entity.getType(), entity.getBlockPos(), error);
            }
            return null;
        }
    }

    /** Parts of one multiblock storage hand out the same storage object: the same contents. */
    @Override
    public Object inventory() {
        return storage;
    }

    @Override
    public int size() {
        return views.size();
    }

    @Override
    public ItemStack peek(int slot) {
        StorageView<ItemVariant> view = views.get(slot);
        if (view.isResourceBlank() || view.getAmount() <= 0) {
            return ItemStack.EMPTY;
        }

        return view.getResource().toStack(toInt(view.getAmount()));
    }

    @Override
    public int limit(int slot) {
        return toInt(views.get(slot).getCapacity());
    }

    @Override
    public ItemStack insert(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || Transaction.isOpen() || !(views.get(slot) instanceof SingleSlotStorage<ItemVariant> into)) {
            return stack;
        }

        long inserted;
        try (Transaction transaction = Transaction.openOuter()) {
            inserted = into.insert(ItemVariant.of(stack), stack.getCount(), transaction);
            if (!simulate) {
                transaction.commit();
            }
        }

        int went = (int)Math.max(0, Math.min(inserted, stack.getCount()));
        return went == 0 ? stack : stack.copyWithCount(stack.getCount() - went);
    }

    @Override
    public ItemStack extract(int slot, int amount, boolean simulate) {
        StorageView<ItemVariant> view = views.get(slot);
        if (amount <= 0 || Transaction.isOpen() || view.isResourceBlank()) {
            return ItemStack.EMPTY;
        }

        ItemVariant resource = view.getResource();
        long extracted;
        try (Transaction transaction = Transaction.openOuter()) {
            extracted = view.extract(resource, amount, transaction);
            if (!simulate) {
                transaction.commit();
            }
        }

        int got = (int)Math.max(0, Math.min(extracted, amount));
        return got == 0 ? ItemStack.EMPTY : resource.toStack(got);
    }

    private static int toInt(long amount) {
        return (int)Math.max(0, Math.min(amount, Integer.MAX_VALUE));
    }
}
