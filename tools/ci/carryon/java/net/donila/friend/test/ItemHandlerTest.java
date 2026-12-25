package net.donila.friend.test;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.donila.friend.box.ItemSlots;
import net.donila.friend.box.SlotStore;
import net.donila.friend.box.Storage;
import net.donila.friend.module.FriendModules;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnchantmentTableBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

/**
 * Item counts through Borya's item-handler storage path (Storage.Kind.HANDLER, SlotStore) without another mod.
 *
 * <p>Vanilla has no block that exposes only an item handler, so the probe attaches one: enchanting tables get a
 * drawer-like handler (27 slots holding up to 1000 each), lecterns get a voiding one (accepts everything, keeps
 * nothing, like a full drawer with a void upgrade). Beacons get the drawer-like handler too, read through a
 * {@link Storage#slots} reader the way a mod adapter does it: slot 2 is locked to cobblestone while empty, slot 1
 * must not be taken from.
 */
final class ItemHandlerTest {
    private static final ResourceLocation DRAWER = new ResourceLocation("mcfriend_carryon_test", "drawer");
    private static final int DRAWER_LIMIT = 1000;

    private ItemHandlerTest() {}

    static void attach() {
        MinecraftForge.EVENT_BUS.addGenericListener(BlockEntity.class, ItemHandlerTest::attachHandler);
        Storage.slots(state -> state.is(Blocks.BEACON), (entity, plain) -> new Locked(plain));
    }

    private static void attachHandler(AttachCapabilitiesEvent<BlockEntity> event) {
        if (event.getObject() instanceof EnchantmentTableBlockEntity || event.getObject() instanceof BeaconBlockEntity) {
            event.addCapability(DRAWER, new Provider(new Drawer()));
        } else if (event.getObject() instanceof LecternBlockEntity) {
            event.addCapability(DRAWER, new Provider(new Voiding()));
        }
    }

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("mcfriend_item_handler_test")
            .requires(source -> source.hasPermission(4))
            .executes(context -> {
                run(context.getSource().getLevel());
                context.getSource().sendSuccess(() -> Component.literal("CI_ITEM_HANDLER_OK"), false);
                return 1;
            }));
    }

    private static void run(ServerLevel world) throws CommandSyntaxException {
        BlockPos drawerAt = new BlockPos(8, 100, 12);
        BlockPos voidAt = new BlockPos(10, 100, 12);
        BlockPos lockedAt = new BlockPos(12, 100, 12);
        world.setBlockAndUpdate(drawerAt, Blocks.ENCHANTING_TABLE.defaultBlockState());
        world.setBlockAndUpdate(voidAt, Blocks.LECTERN.defaultBlockState());
        world.setBlockAndUpdate(lockedAt, Blocks.BEACON.defaultBlockState());
        try {
            drawer(world, drawerAt);
            voiding(world, voidAt);
            locked(world, lockedAt);
        } finally {
            world.setBlockAndUpdate(drawerAt, Blocks.AIR.defaultBlockState());
            world.setBlockAndUpdate(voidAt, Blocks.AIR.defaultBlockState());
            world.setBlockAndUpdate(lockedAt, Blocks.AIR.defaultBlockState());
            FriendModules.setOption(Storage.ITEM_HANDLERS, true);
        }
    }

    private static void drawer(ServerLevel world, BlockPos at) throws CommandSyntaxException {
        require(Storage.kind(world, at) == Storage.Kind.HANDLER && Storage.container(world, at) == null, "kind");
        IItemHandler handler = handler(world, at);
        handler.insertItem(0, new ItemStack(Items.COBBLESTONE, 900), false);
        handler.insertItem(1, new ItemStack(Items.TORCH, 20), false);

        SimpleContainer bag = new SimpleContainer(9);
        bag.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        bag.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        bag.setItem(2, new ItemStack(Items.DIRT, 32));
        SlotStore store = Storage.handler(world, at);
        require(store != null && store.room(new ItemStack(Items.DIRT, 32)) == 0, "no slot holds dirt yet");
        require(store.room(new ItemStack(Items.COBBLESTONE, 128)) == 100, "room is what the slot shows");
        require(store.putFrom(bag, stack -> true, 1000) == 100, "only cobblestone goes in, up to the limit");
        require(handler.getStackInSlot(0).getCount() == DRAWER_LIMIT && count(bag, Items.COBBLESTONE) == 28
            && count(bag, Items.DIRT) == 32 && store.count(stack -> stack.is(Items.DIRT)) == 0, "counts after putting");
        require(Storage.handler(world, at).putFrom(bag, stack -> true, 1000) == 0, "a full slot takes nothing");

        SlotStore again = Storage.handler(world, at);
        require(again.take(stack -> stack.is(Items.TORCH), 15, bag) == 15
            && handler.getStackInSlot(1).getCount() == 5 && count(bag, Items.TORCH) == 15, "torches taken exactly");
        require(again.take(stack -> stack.is(Items.COBBLESTONE), 200, bag) == 200
            && handler.getStackInSlot(0).getCount() == 800 && count(bag, Items.COBBLESTONE) == 228,
            "more than a stack comes out of one slot");

        SimpleContainer full = new SimpleContainer(1);
        full.setItem(0, new ItemStack(Items.DIRT, 64));
        require(again.take(stack -> stack.is(Items.COBBLESTONE), 10, full) == 0
            && handler.getStackInSlot(0).getCount() == 800 && full.getItem(0).getCount() == 64,
            "a full bag takes nothing");
        require(count(bag, Items.COBBLESTONE) + handler.getStackInSlot(0).getCount() == 1028
            && count(bag, Items.TORCH) + handler.getStackInSlot(1).getCount() == 20, "nothing lost or doubled");

        FriendModules.setOption(Storage.ITEM_HANDLERS, false);
        require(Storage.kind(world, at) == Storage.Kind.NONE && Storage.handler(world, at) == null, "switched off");
        FriendModules.setOption(Storage.ITEM_HANDLERS, true);

        world.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        require(Storage.handler(world, at) == null && !Storage.is(world, at), "broken storage is gone");
    }

    private static void voiding(ServerLevel world, BlockPos at) throws CommandSyntaxException {
        Voiding handler = (Voiding) handler(world, at);
        ItemStack ten = new ItemStack(Items.COBBLESTONE, 10);
        handler.shown = Voiding.LIMIT;
        require(Storage.handler(world, at).put(ten).getCount() == 10 && handler.taken == 0, "a full voiding slot gets nothing");
        handler.shown = 5;
        require(Storage.handler(world, at).put(ten).getCount() == 9 && handler.taken == 1,
            "a voiding slot with room loses one probe item, not the batch");
        require(Storage.handler(world, at).put(ten).getCount() == 10 && handler.taken == 1, "after the loss nothing goes there");
        require(Storage.handler(world, at).room(ten) == 0, "no room is reported after the loss");
    }

    private static void locked(ServerLevel world, BlockPos at) throws CommandSyntaxException {
        IItemHandler handler = handler(world, at);
        handler.insertItem(0, new ItemStack(Items.COBBLESTONE, 990), false);
        handler.insertItem(1, new ItemStack(Items.TORCH, 10), false);
        SimpleContainer bag = new SimpleContainer(9);
        bag.setItem(0, new ItemStack(Items.COBBLESTONE, 64));

        SlotStore store = Storage.handler(world, at);
        require(store != null && store.room(new ItemStack(Items.COBBLESTONE, 64)) == 64, "a locked slot has room");
        require(store.putFrom(bag, stack -> true, 64) == 64 && handler.getStackInSlot(0).getCount() == DRAWER_LIMIT
            && handler.getStackInSlot(2).getCount() == 54 && handler.getStackInSlot(3).isEmpty() && bag.isEmpty(),
            "the slot with cobblestone fills first, then the one locked to it, no other slot");
        require(!store.has(stack -> stack.is(Items.TORCH)) && store.count(stack -> stack.is(Items.TORCH)) == 0
            && store.take(stack -> stack.is(Items.TORCH), 5, bag) == 0 && handler.getStackInSlot(1).getCount() == 10
            && bag.isEmpty(), "a slot the mod keeps is neither counted nor taken from");
        require(store.take(stack -> stack.is(Items.COBBLESTONE), 64, bag) == 64 && count(bag, Items.COBBLESTONE) == 64
            && handler.getStackInSlot(0).getCount() + handler.getStackInSlot(2).getCount() == 990,
            "nothing lost or doubled");
    }

    private static IItemHandler handler(ServerLevel world, BlockPos at) throws CommandSyntaxException {
        BlockEntity entity = world.getBlockEntity(at);
        require(entity != null, "block entity at " + at.toShortString());
        IItemHandler handler = entity.getCapability(ForgeCapabilities.ITEM_HANDLER, null).orElse(null);
        require(handler != null, "probe handler attached");
        return handler;
    }

    private static int count(Container box, net.minecraft.world.item.Item item) {
        int total = 0;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            if (box.getItem(slot).is(item)) total += box.getItem(slot).getCount();
        }
        return total;
    }

    private static void require(boolean condition, String detail) throws CommandSyntaxException {
        if (!condition) throw new SimpleCommandExceptionType(Component.literal("Item handler: " + detail)).create();
    }

    /** Drawer-like: one item type per slot, far more than a stack. */
    private static final class Drawer extends ItemStackHandler {
        private Drawer() {
            super(27);
        }

        @Override
        public int getSlotLimit(int slot) {
            return DRAWER_LIMIT;
        }

        @Override
        protected int getStackLimit(int slot, ItemStack stack) {
            return DRAWER_LIMIT;
        }
    }

    /** One slot that always shows {@link #shown} cobblestone and swallows whatever goes in. */
    private static final class Voiding implements IItemHandler {
        static final int LIMIT = 64;
        int shown;
        int taken;

        @Override
        public int getSlots() {
            return 27;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return slot == 0 ? new ItemStack(Items.COBBLESTONE, shown) : ItemStack.EMPTY;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (!simulate) taken += stack.getCount();
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return LIMIT;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return true;
        }
    }

    /** The loader's slots as a mod adapter reads them: slot 2 is locked to cobblestone, slot 1 is the mod's own. */
    private record Locked(ItemSlots plain) implements ItemSlots {
        @Override
        public int size() {
            return plain.size();
        }

        @Override
        public ItemStack peek(int slot) {
            return plain.peek(slot);
        }

        @Override
        public int limit(int slot) {
            return plain.limit(slot);
        }

        @Override
        public ItemStack insert(int slot, ItemStack stack, boolean simulate) {
            return plain.insert(slot, stack, simulate);
        }

        @Override
        public ItemStack extract(int slot, int amount, boolean simulate) {
            return plain.extract(slot, amount, simulate);
        }

        @Override
        public ItemStack label(int slot) {
            return slot == 2 && plain.peek(slot).isEmpty() ? new ItemStack(Items.COBBLESTONE) : plain.peek(slot);
        }

        @Override
        public boolean mayTake(int slot) {
            return slot != 1;
        }
    }

    private record Provider(IItemHandler handler) implements ICapabilityProvider {
        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            return ForgeCapabilities.ITEM_HANDLER.orEmpty(capability, LazyOptional.of(this::handler));
        }
    }
}
