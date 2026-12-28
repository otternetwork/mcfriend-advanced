package net.donila.friend.task;

import java.util.stream.IntStream;
import net.donila.friend.entity.BoryaSack;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Общие клетки мешка отдельным Container: туда заказ берёт из хранилища мода ({@code SlotStore.take} кладёт в любые
 * клетки, что ему дали). Без клеток инструментов и блоков и без ещё не открытых клеток - как
 * {@code CraftOrderTask.intoBag}. Своего содержимого нет, всё лежит в самом мешке.
 */
final class GeneralCells implements Container {
    private final Container bag;
    private final int[] cells;

    GeneralCells(Container bag) {
        this.bag = bag;
        this.cells = IntStream.range(0, Math.min(BoryaSack.USUALLY2, bag.getContainerSize()))
            .filter(cell -> !(bag instanceof BoryaSack) || BoryaSack.availableSlot(cell))
            .toArray();
    }

    @Override
    public int getContainerSize() {
        return this.cells.length;
    }

    @Override
    public int getMaxStackSize() {
        return this.bag.getMaxStackSize();
    }

    @Override
    public boolean isEmpty() {
        return IntStream.of(this.cells).allMatch(cell -> this.bag.getItem(cell).isEmpty());
    }

    @Override
    public ItemStack getItem(int slot) {
        return this.bag.getItem(this.cells[slot]);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        return this.bag.removeItem(this.cells[slot], amount);
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return this.bag.removeItemNoUpdate(this.cells[slot]);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        this.bag.setItem(this.cells[slot], stack);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return this.bag.canPlaceItem(this.cells[slot], stack);
    }

    @Override
    public void setChanged() {
        this.bag.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return this.bag.stillValid(player);
    }

    @Override
    public void clearContent() {
        for (int cell : this.cells) {
            this.bag.setItem(cell, ItemStack.EMPTY);
        }
    }
}
