package net.donila.friend.box;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import net.donila.friend.GameBootstrap;
import net.donila.friend.mixin.ContainerLootAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

class StorageLootTest {
    /** Tests run without mixins, so the chest answers for its loot table itself. */
    private static class LootChest extends ChestBlockEntity implements ContainerLootAccess {
        private LootChest() {
            super(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        }

        @Override
        public ResourceLocation mcfriend$lootTable() {
            return this.lootTable;
        }
    }

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** Made without its constructor: that one asks the loader for things only a started game has. */
    private static LootChest chest(ResourceLocation lootTable) throws ReflectiveOperationException {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        LootChest chest = (LootChest)((Unsafe)unsafeField.get(null)).allocateInstance(LootChest.class);
        chest.setLootTable(lootTable, 0L);
        return chest;
    }

    @Test
    void onlyAChestWithALootTableIsUnopened() throws ReflectiveOperationException {
        assertTrue(Storage.unopenedLoot(chest(BuiltInLootTables.SIMPLE_DUNGEON)));
        assertFalse(Storage.unopenedLoot(chest(null)));
        assertFalse(Storage.unopenedLoot(null));
    }

    @Test
    void askingDoesNotGenerateTheLoot() throws ReflectiveOperationException {
        LootChest chest = chest(BuiltInLootTables.SIMPLE_DUNGEON);
        Storage.unopenedLoot(chest);
        assertTrue(Storage.unopenedLoot(chest));
    }
}
