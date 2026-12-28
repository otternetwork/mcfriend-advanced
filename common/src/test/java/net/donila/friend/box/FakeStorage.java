package net.donila.friend.box;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import sun.misc.Unsafe;

/** Slots of a storage block of some mod, for tests: what lies there, how much fits, and the ways it may lie. */
public final class FakeStorage implements ItemSlots {
    /** Its extract, for real, hands out no more than this in all; simulate promises whatever is shown. */
    public int reallyGives = Integer.MAX_VALUE;
    /** Takes in anything and destroys what is over the limit, also what is put into a slot with room. */
    public boolean swallows;
    /** The mod does not let him take from this slot. */
    public int closedSlot = -1;
    /** What {@link #inventory} answers; by default this object. */
    public Object sharedInventory = this;
    private final int limit;
    private final ItemStack[] slots;

    public FakeStorage(int limit, ItemStack... slots) {
        this.limit = limit;
        this.slots = Arrays.copyOf(slots, slots.length);
    }

    /** The store as Borya's tasks get it, with the general rule: put only to the same item. */
    public SlotStore at(BlockPos where) {
        return new SlotStore(emptyLevel(), where, this, SlotStore.SAME_ITEM);
    }

    public int count(Item item) {
        Predicate<ItemStack> same = stack -> stack.is(item);
        return Arrays.stream(this.slots).filter(same).mapToInt(ItemStack::getCount).sum();
    }

    /** A level made without its constructor (that needs a server): the store only asks it for its dimension. */
    private static ServerLevel emptyLevel() {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            return (ServerLevel)((Unsafe)unsafeField.get(null)).allocateInstance(ServerLevel.class);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    @Override
    public Object inventory() {
        return this.sharedInventory;
    }

    @Override
    public int size() {
        return this.slots.length;
    }

    @Override
    public ItemStack peek(int slot) {
        return this.slots[slot];
    }

    @Override
    public int limit(int slot) {
        return this.limit;
    }

    @Override
    public boolean mayTake(int slot) {
        return slot != this.closedSlot;
    }

    @Override
    public ItemStack insert(int slot, ItemStack stack, boolean simulate) {
        if (this.swallows) {
            return ItemStack.EMPTY;
        }

        int went = Math.min(stack.getCount(), this.limit - this.slots[slot].getCount());
        if (!simulate) {
            this.slots[slot] = stack.copyWithCount(this.slots[slot].getCount() + went);
        }

        return stack.copyWithCount(stack.getCount() - went);
    }

    @Override
    public ItemStack extract(int slot, int amount, boolean simulate) {
        ItemStack there = this.slots[slot];
        int went = Math.min(amount, there.getCount());
        if (simulate) {
            return there.copyWithCount(went);
        }

        went = Math.min(went, this.reallyGives);
        this.reallyGives -= went;
        ItemStack given = there.copyWithCount(went);
        this.slots[slot] = there.copyWithCount(there.getCount() - went);
        return given;
    }
}
