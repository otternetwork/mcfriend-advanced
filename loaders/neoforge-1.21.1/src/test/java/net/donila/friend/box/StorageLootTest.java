package net.donila.friend.box;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import net.donila.friend.GameBootstrap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

class StorageLootTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /** Made without its constructor: that one asks the loader for things only a started game has. */
    private static ChestBlockEntity chest(ResourceKey<LootTable> lootTable) throws ReflectiveOperationException {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Unsafe unsafe = (Unsafe)unsafeField.get(null);
        ChestBlockEntity chest = (ChestBlockEntity)unsafe.allocateInstance(ChestBlockEntity.class);
        chest.setLootTable(lootTable);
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
        ChestBlockEntity chest = chest(BuiltInLootTables.SIMPLE_DUNGEON);
        Storage.unopenedLoot(chest);
        assertTrue(Storage.unopenedLoot(chest));
    }
}
