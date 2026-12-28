package net.donila.friend.neoforge;

import java.lang.reflect.Method;
import net.donila.friend.box.ItemSlots;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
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
    private static final String BACKPACKS = "sophisticatedbackpacks";
    private static final ResourceLocation STORAGE_UUID =
        ResourceLocation.fromNamespaceAndPath("sophisticatedcore", "storage_uuid");
    private static boolean warned;
    private static boolean backpackWarned;
    private static BackpackApi backpackApi;
    private static boolean backpackApiTried;

    private final IItemHandler handler;

    public NeoItemSlots(IItemHandler handler) {
        this.handler = handler;
    }

    static void install() {
        ItemSlots.install(NeoItemSlots::of);
        ItemSlots.installItems(NeoItemSlots::insideBackpack);
    }

    /**
     * Contents of a Sophisticated Backpacks backpack item, read only: the wrapper's whole inventory
     * ({@code BackpackWrapper.fromStack(stack).getInventoryHandler()}, by reflection), else the item's
     * {@code Capabilities.ItemHandler.ITEM}. A backpack without {@code sophisticatedcore:storage_uuid} was never
     * filled; asking for its wrapper would make the mod create storage for it, so it is skipped.
     */
    static ItemSlots insideBackpack(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        boolean backpack = id.getNamespace().equals(BACKPACKS)
            && (id.getPath().equals("backpack") || id.getPath().endsWith("_backpack"));
        DataComponentType<?> storageUuid = backpack ? BuiltInRegistries.DATA_COMPONENT_TYPE.get(STORAGE_UUID) : null;
        if (storageUuid == null || !stack.has(storageUuid)) {
            return null;
        }

        try {
            BackpackApi api = backpackApi();
            Object wrapper = api == null ? null : api.fromStack.invoke(null, stack);
            IItemHandler inventory = wrapper == null ? null : (IItemHandler) api.inventoryHandler.invoke(wrapper);
            if (inventory == null) {
                inventory = stack.getCapability(Capabilities.ItemHandler.ITEM);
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

    /** Methods of Sophisticated Backpacks / Sophisticated Core, found once. */
    private static final class BackpackApi {
        final Method fromStack;
        final Method inventoryHandler;

        BackpackApi() throws ReflectiveOperationException {
            fromStack = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper")
                .getMethod("fromStack", ItemStack.class);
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
