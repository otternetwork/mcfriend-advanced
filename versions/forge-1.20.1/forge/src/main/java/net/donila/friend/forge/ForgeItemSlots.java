package net.donila.friend.forge;

import java.lang.reflect.Method;
import net.donila.friend.box.ItemSlots;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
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
    private static final String BACKPACKS = "sophisticatedbackpacks";
    private static final String CONTENTS_UUID = "contentsUuid";
    private static boolean warned;
    private static boolean backpackWarned;
    private static BackpackApi backpackApi;
    private static boolean backpackApiTried;

    private final IItemHandler handler;

    public ForgeItemSlots(IItemHandler handler) {
        this.handler = handler;
    }

    static void install() {
        ItemSlots.install(ForgeItemSlots::of);
        ItemSlots.installItems(ForgeItemSlots::insideBackpack);
    }

    /**
     * Contents of a Sophisticated Backpacks backpack item, read only: the wrapper's whole inventory (its
     * {@code getInventoryHandler}, reached through the mod's capability by reflection), else the item's plain
     * item-handler capability. A backpack without a contents id was never filled; asking for its handler would
     * make the mod create storage for it, so it is skipped.
     */
    static ItemSlots insideBackpack(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        CompoundTag tag = stack.getTag();
        boolean backpack = id.getNamespace().equals(BACKPACKS)
            && (id.getPath().equals("backpack") || id.getPath().endsWith("_backpack"));
        if (!backpack || tag == null || !tag.contains(CONTENTS_UUID)) {
            return null;
        }

        try {
            BackpackApi api = backpackApi();
            Object wrapper = api == null ? null : stack.getCapability(api.wrapperCapability).resolve().orElse(null);
            IItemHandler inventory = wrapper == null ? null : (IItemHandler) api.inventoryHandler.invoke(wrapper);
            if (inventory == null) {
                inventory = stack.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null);
            }
            return inventory == null ? null : new ReadOnly(inventory);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (!backpackWarned) {
                backpackWarned = true;
                LOGGER.warn("contents of backpack {} could not be read; backpacks are not counted", id, error);
            }
            return null;
        }
    }

    private static BackpackApi backpackApi() {
        if (!backpackApiTried) {
            backpackApiTried = true;
            try {
                backpackApi = new BackpackApi();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                LOGGER.info("Sophisticated Backpacks wrapper API unavailable, backpack items are read through "
                    + "their item handler: {}", error.toString());
            }
        }
        return backpackApi;
    }

    /** Capability and method of Sophisticated Backpacks / Sophisticated Core, found once. */
    private static final class BackpackApi {
        final Capability<?> wrapperCapability;
        final Method inventoryHandler;

        BackpackApi() throws ReflectiveOperationException {
            Class<?> capabilities = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.api.CapabilityBackpackWrapper");
            Object capability = capabilities.getMethod("getCapabilityInstance").invoke(null);
            if (!(capability instanceof Capability<?> found)) {
                throw new ClassNotFoundException("no backpack wrapper capability: " + capability);
            }
            wrapperCapability = found;
            inventoryHandler = Class.forName("net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper")
                .getMethod("getInventoryHandler");
        }
    }

    /** Slots of an item's inventory that can only be looked at: nothing is put in or taken out through them. */
    private record ReadOnly(IItemHandler inventory) implements ItemSlots {
        @Override
        public int size() {
            return inventory.getSlots();
        }

        @Override
        public ItemStack peek(int slot) {
            return inventory.getStackInSlot(slot);
        }

        @Override
        public int limit(int slot) {
            return inventory.getSlotLimit(slot);
        }

        @Override
        public ItemStack insert(int slot, ItemStack stack, boolean simulate) {
            return stack;
        }

        @Override
        public ItemStack extract(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean mayPut(int slot, ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayTake(int slot) {
            return false;
        }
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
