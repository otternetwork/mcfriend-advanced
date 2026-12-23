package net.donila.friend.neoforge;

import net.donila.friend.box.ItemSlots;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge item-handler block capability of a block entity, seen through the loader-neutral {@link ItemSlots}.
 *
 * <p>Every call goes straight to the mod's own handler (null side: the block's whole inventory), so its limits,
 * locks and filters stay in charge. The capability is queried again for every {@link #of} call, never cached.
 */
public final class NeoItemSlots implements ItemSlots {

    private static final Logger LOGGER = LoggerFactory.getLogger("mcfriend");
    private static boolean warned;

    private final IItemHandler handler;

    public NeoItemSlots(IItemHandler handler) {
        this.handler = handler;
    }

    static void install() {
        ItemSlots.install(NeoItemSlots::of);
    }

    public static ItemSlots of(BlockEntity entity) {
        Level level = entity.getLevel();
        if (level == null) {
            return null;
        }

        try {
            IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, entity.getBlockPos(),
                entity.getBlockState(), entity, null);
            return handler == null ? null : new NeoItemSlots(handler);
        } catch (RuntimeException error) {
            // A broken capability of one mod must not stop Borya's chest search; it simply is no storage.
            if (!warned) {
                warned = true;
                LOGGER.warn("item handler of {} at {} failed; such blocks are not used as storage",
                    entity.getType(), entity.getBlockPos(), error);
            }
            return null;
        }
    }

    @Override
    public int size() {
        return handler.getSlots();
    }

    @Override
    public ItemStack peek(int slot) {
        return handler.getStackInSlot(slot);
    }

    @Override
    public int limit(int slot) {
        return handler.getSlotLimit(slot);
    }

    @Override
    public ItemStack insert(int slot, ItemStack stack, boolean simulate) {
        return handler.insertItem(slot, stack, simulate);
    }

    @Override
    public ItemStack extract(int slot, int amount, boolean simulate) {
        return handler.extractItem(slot, amount, simulate);
    }
}
