package net.donila.friend.box;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import net.donila.friend.GameBootstrap;
import net.donila.friend.mixin.ContainerLockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.LockCode;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

class StorageLockTest {
    /** Tests run without mixins, so the furnace answers for its lock itself. */
    private static class LockableFurnace extends FurnaceBlockEntity implements ContainerLockAccess {
        private LockCode lock;

        private LockableFurnace() {
            super(BlockPos.ZERO, Blocks.FURNACE.defaultBlockState());
        }

        @Override
        public LockCode mcfriend$lockKey() {
            return this.lock;
        }
    }

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** Made without its constructor: that one asks the loader for things only a started game has. */
    private static LockableFurnace furnace(LockCode lock) {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            Object made = ((Unsafe)unsafeField.get(null)).allocateInstance(LockableFurnace.class);
            LockableFurnace furnace = (LockableFurnace)made;
            furnace.lock = lock;
            return furnace;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    @Test
    void aFurnaceWithALockIsLockedForEmptyPaws() {
        assertTrue(Storage.locked(furnace(new LockCode("key"))));
    }

    @Test
    void withoutALockOrWithoutABlockEntityNothingIsLocked() {
        assertFalse(Storage.locked(furnace(LockCode.NO_LOCK)));
        assertFalse(Storage.locked(null));
    }
}
