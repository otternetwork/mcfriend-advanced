package net.donila.friend.forge;

import net.donila.friend.box.ItemSlots;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge item-handler capability of a block entity, seen through the loader-neutral {@link ItemSlots}.
 *
 * <p>Every call goes straight to the mod's own handler (no side: the block's whole inventory), so its limits,
 * locks and filters stay in charge. The handler is looked up again for every {@link #of} call, never cached.
 */
public final class ForgeItemSlots implements ItemSlots {

    private static final Logger LOGGER = LoggerFactory.getLogger("mcfriend");
    private static boolean warned;

    private final IItemHandler handler;

    public ForgeItemSlots(IItemHandler handler) {
        this.handler = handler;
    }

    static void install() {
        ItemSlots.install(ForgeItemSlots::of);
    }

    public static ItemSlots of(BlockEntity entity) {
        try {
            return entity.getCapability(ForgeCapabilities.ITEM_HANDLER, null)
                .resolve().map(ForgeItemSlots::new).orElse(null);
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

    /** Parts of one multiblock storage hand out the same handler: the same contents. */
    @Override
    public Object inventory() {
        return handler;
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
