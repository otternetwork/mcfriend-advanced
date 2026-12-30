package net.donila.friend.box;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import net.minecraft.world.level.block.entity.LidBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class Box {
    private Box() {
    }

    public static Container at(Level level, BlockPos where) {
        if (trapped(level, where)) {
            return null;
        } else {
            BlockState state = level.getBlockState(where);
            if (state.getBlock() instanceof ChestBlock chest) {
                return ChestBlock.getContainer(chest, state, level, where, true);
            } else {
                return level.getBlockEntity(where) instanceof Container box ? box : null;
            }
        }
    }

    public static boolean trapped(Level level, BlockPos where) {
        return trapped(level.getBlockState(where));
    }

    // Сундук-ловушка даёт сигнал, когда его открывают. Ловушки модов (ironchest) - не TrappedChestBlock, но сигнал
    // дают так же.
    public static boolean trapped(BlockState state) {
        return state.getBlock() instanceof TrappedChestBlock || state.isSignalSource();
    }

    public static boolean visible(Level level, Vec3 eyes, BlockPos where) {
        BlockHitResult hit = level.clip(new ClipContext(eyes, Vec3.atCenterOf(where), Block.COLLIDER, Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == Type.MISS || hit.getBlockPos().equals(where);
    }

    public static int moveOne(Container from, Container into, Predicate<ItemStack> fits) {
        if (from != null && into != null) {
            for (int slot = 0; slot < from.getContainerSize(); slot++) {
                ItemStack stack = from.getItem(slot);
                if (!stack.isEmpty() && fits.test(stack)) {
                    int was = stack.getCount();
                    int left = fit(into, stack.copyWithCount(was));
                    int went = was - left;
                    if (went != 0) {
                        stack.shrink(went);
                        from.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
                        from.setChanged();
                        into.setChanged();
                        return went;
                    }
                }
            }

            return 0;
        } else {
            return 0;
        }
    }

    public static void open(Level level, BlockPos where) {
        lid(level, where, true);
    }

    public static void close(Level level, BlockPos where) {
        lid(level, where, false);
    }

    private static void lid(Level level, BlockPos where, boolean open) {
        BlockState state = level.getBlockState(where);
        if (state.getBlock() instanceof ChestBlock) {
            level.blockEvent(where, state.getBlock(), 1, open ? 1 : 0);
            Direction other = ChestBlock.getConnectedDirection(state);
            if (state.getValue(BlockStateProperties.CHEST_TYPE) != ChestType.SINGLE) {
                BlockPos half = where.relative(other);
                level.blockEvent(half, level.getBlockState(half).getBlock(), 1, open ? 1 : 0);
            }

            sound(level, where, open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE);
        } else {
            if (state.getBlock() instanceof BarrelBlock) {
                // У бочки крышка - свойство OPEN блока, а не blockEvent, как у сундука; ставим его так же, как сама бочка, когда её открывает игрок.
                if (state.getValue(BarrelBlock.OPEN) != open) {
                    level.setBlock(where, state.setValue(BarrelBlock.OPEN, open), 3);
                }

                sound(level, where, open ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE);
            } else if (level.getBlockEntity(where) instanceof LidBlockEntity) {
                // Крышка как у сундука (железные сундуки): тот же blockEvent 1 с числом открывших и тот же звук.
                level.blockEvent(where, state.getBlock(), 1, open ? 1 : 0);
                sound(level, where, open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE);
            }
        }
    }

    private static void sound(Level level, BlockPos where, SoundEvent what) {
        level.playSound(
            null, where.getX() + 0.5, where.getY() + 0.5, where.getZ() + 0.5, what, SoundSource.BLOCKS, 0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F
        );
    }

    public static int count(Container box, Predicate<ItemStack> fits) {
        if (box == null) {
            return 0;
        }

        int total = 0;

        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack stack = box.getItem(slot);
            if (!stack.isEmpty() && fits.test(stack)) {
                total += stack.getCount();
            }
        }

        return total;
    }

    public static boolean has(Container box, Predicate<ItemStack> fits) {
        if (box == null) {
            return false;
        }

        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack stack = box.getItem(slot);
            if (!stack.isEmpty() && fits.test(stack)) {
                return true;
            }
        }

        return false;
    }

    public static int move(Container from, Container into, Predicate<ItemStack> fits, int howMany) {
        if (from != null && into != null && howMany > 0) {
            int moved = 0;

            for (int slot = 0; slot < from.getContainerSize() && moved < howMany; slot++) {
                ItemStack stack = from.getItem(slot);
                if (!stack.isEmpty() && fits.test(stack)) {
                    int want = Math.min(stack.getCount(), howMany - moved);
                    ItemStack part = stack.copyWithCount(want);
                    int left = fit(into, part);
                    int went = want - left;
                    if (went == 0) {
                        continue;
                    }

                    stack.shrink(went);
                    if (stack.isEmpty()) {
                        from.setItem(slot, ItemStack.EMPTY);
                    } else {
                        from.setItem(slot, stack);
                    }

                    moved += went;
                }
            }

            if (moved > 0) {
                from.setChanged();
                into.setChanged();
            }

            return moved;
        } else {
            return 0;
        }
    }

    // Сколько ещё таких вещей примет слот: пусто или то же самое, и не больше предела ни вещи, ни хранилища (у модового
    // он бывает меньше 64). Одно правило и для «есть ли место», и для самой укладки. canPlaceItem смотрит вызывающий.
    public static int roomInSlot(Container into, int slot, ItemStack stack) {
        ItemStack there = into.getItem(slot);
        if (!there.isEmpty() && !ItemStack.isSameItemSameComponents(there, stack)) {
            return 0;
        }

        // Предел именно для этой вещи: у хранилища мода он бывает ещё меньше, и setItem обрежет лишнее.
        return Math.max(0, Math.min(stack.getMaxStackSize(), into.getMaxStackSize(stack)) - there.getCount());
    }

    // Сколько из stack положит fit, ничего не меняя: те же слоты, те же пределы (SlotStore берёт из хранилища мода
    // ровно столько, сколько влезет в мешок).
    public static int room(Container into, ItemStack stack) {
        int room = 0;

        for (int slot = 0; slot < into.getContainerSize() && room < stack.getCount(); slot++) {
            if (!into.getItem(slot).isEmpty()) {
                room += roomInSlot(into, slot, stack);
            }
        }

        for (int slot = 0; slot < into.getContainerSize() && room < stack.getCount(); slot++) {
            if (into.getItem(slot).isEmpty() && into.canPlaceItem(slot, stack.copyWithCount(1))) {
                room += roomInSlot(into, slot, stack);
            }
        }

        return Math.min(room, stack.getCount());
    }

    static int fit(Container into, ItemStack stack) {
        int left = stack.getCount();

        for (int slot = 0; slot < into.getContainerSize() && left > 0; slot++) {
            ItemStack there = into.getItem(slot);
            int put = there.isEmpty() ? 0 : Math.min(roomInSlot(into, slot, stack), left);
            if (put > 0) {
                there.grow(put);
                into.setItem(slot, there);
                left -= put;
            }
        }

        for (int slot = 0; slot < into.getContainerSize() && left > 0; slot++) {
            if (into.getItem(slot).isEmpty()) {
                ItemStack part = stack.copyWithCount(1);
                if (into.canPlaceItem(slot, part)) {
                    int put = Math.min(roomInSlot(into, slot, stack), left);
                    into.setItem(slot, stack.copyWithCount(put));
                    left -= put;
                }
            }
        }

        return left;
    }
}
