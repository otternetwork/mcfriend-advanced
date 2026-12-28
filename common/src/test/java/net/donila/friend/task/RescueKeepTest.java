package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.GameBootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RescueKeepTest {
    private static final UUID ALEX = new UUID(1L, 2L);
    private static final UUID SAM = new UUID(3L, 4L);

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, Rescue.Kept> kept(Rescue rescue) throws ReflectiveOperationException {
        Field field = Rescue.class.getDeclaredField("kept");
        field.setAccessible(true);
        return (Map<UUID, Rescue.Kept>)field.get(rescue);
    }

    @Test
    void twoLoadsOfOneOwnerAddUpAndOtherOwnersStayApart() throws ReflectiveOperationException {
        Rescue rescue = new Rescue();
        rescue.keep(ALEX, "Alex", List.of(new ItemStack(Items.BREAD, 12), new ItemStack(Items.IRON_BOOTS)));
        rescue.keep(SAM, "Sam", List.of(new ItemStack(Items.DIAMOND, 3)));
        rescue.keep(ALEX, "Alex", List.of(new ItemStack(Items.BREAD, 5)));

        Rescue.Kept alex = kept(rescue).get(ALEX);
        assertEquals("Alex", alex.name);
        assertEquals(3, alex.things.size());
        assertEquals(18, alex.dropped);
        assertEquals(18, alex.gathered);
        Rescue.Kept sam = kept(rescue).get(SAM);
        assertEquals(1, sam.things.size());
        assertEquals(3, sam.dropped);
        assertEquals(3, sam.gathered);
    }

    @Test
    void itemsMissingFromAnotherDeathStayMissing() throws ReflectiveOperationException {
        Rescue rescue = new Rescue();
        rescue.keep(ALEX, "Alex", List.of(new ItemStack(Items.BREAD, 12)));
        kept(rescue).get(ALEX).dropped += 7;
        rescue.keep(ALEX, "Alex", List.of(new ItemStack(Items.DIAMOND, 3)));

        Rescue.Kept alex = kept(rescue).get(ALEX);
        assertEquals(7, alex.dropped - alex.gathered);
    }

    @Test
    void emptyBodyLeavesNoRecord() throws ReflectiveOperationException {
        Rescue rescue = new Rescue();
        rescue.keep(ALEX, "Alex", List.of());
        assertTrue(kept(rescue).isEmpty());
    }
}
