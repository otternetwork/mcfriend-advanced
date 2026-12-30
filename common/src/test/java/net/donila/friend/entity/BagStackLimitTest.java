package net.donila.friend.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.Properties;
import net.donila.friend.GameBootstrap;
import net.donila.friend.module.FriendModules;
import net.donila.friend.settings.SettingsFile;
import net.donila.friend.task.ToolKind;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

/**
 * Some modpacks raise the stack size of dirt and cobblestone. His bag still holds at most its own limit per slot, and
 * setItem cuts off whatever is above it: a slot must never be filled further than that.
 */
class BagStackLimitTest {
    private static final int RAISED = 128;

    @BeforeAll
    static void startGame() throws ReflectiveOperationException {
        GameBootstrap.start();
        // Tools of other mods are told apart through the loader, which does not run here: that option is off.
        Properties options = new Properties();
        options.setProperty(ToolKind.ID, "false");
        for (Field field : FriendModules.class.getDeclaredFields()) {
            if (field.getType() == SettingsFile.class) {
                field.setAccessible(true);
                field.set(null, new SettingsFile(Path.of("no-settings-file.properties"), options));
            }
        }
    }

    @Test
    void blockSlotIsNotFilledAboveTheLimitOfTheBag() throws ReflectiveOperationException {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Unsafe unsafe = (Unsafe)unsafeField.get(null);
        Field stackSize = stackSizeField();
        // Since 1.20.5 the size is a component of at most 99, which is also the limit of the bag.
        assumeTrue(stackSize != null, "the stack size is not a field of the item in this version");

        long offset = unsafe.objectFieldOffset(stackSize);
        int usual = unsafe.getInt(Items.DIRT, offset);
        unsafe.putInt(Items.DIRT, offset, RAISED);
        try {
            BoryaSack bag = new BoryaSack();
            int limit = bag.getMaxStackSize();
            bag.setItem(BoryaSack.BLOCK_1, new ItemStack(Items.DIRT, limit - 4));
            bag.setItem(BoryaSack.BLOCK_2, new ItemStack(Items.DIRT, limit));
            bag.setItem(0, new ItemStack(Items.DIRT, limit));

            bag.collectMoreBlock();

            assertEquals(limit, bag.getItem(BoryaSack.BLOCK_1).getCount());
            assertEquals(limit, bag.getItem(BoryaSack.BLOCK_2).getCount());
            assertEquals(limit - 4, bag.getItem(0).getCount());
        } finally {
            unsafe.putInt(Items.DIRT, offset, usual);
        }
    }

    /** By its value: the names differ between the loaders. */
    private static Field stackSizeField() throws IllegalAccessException {
        for (Field field : Item.class.getDeclaredFields()) {
            if (field.getType() == int.class && !Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                if (field.getInt(Items.DIRT) == Items.DIRT.getDefaultInstance().getMaxStackSize()) {
                    return field;
                }
            }
        }
        return null;
    }
}
