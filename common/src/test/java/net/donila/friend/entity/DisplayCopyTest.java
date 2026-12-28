package net.donila.friend.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Properties;
import net.donila.friend.GameBootstrap;
import net.donila.friend.module.FriendModules;
import net.donila.friend.settings.SettingsFile;
import net.donila.friend.task.ToolKind;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

/**
 * Copies Borya shows in his hands never reach the save. He is made without his constructor (that needs a running
 * server): only his hands, his bag and a level that knows the registries are filled in.
 */
class DisplayCopyTest {
    private static final int MAIN = 0;
    private static final int OFF = 1;
    private static Unsafe unsafe;
    private static ServerLevel level;
    private BoryaEntity borya;
    private float[] dropChances;

    /** Whether he raises the shield is in entity data, made only by the constructor; here he never does. */
    private static final class IdleBorya extends BoryaEntity {
        private IdleBorya() {
            super(null, null);
        }

        @Override
        public boolean isUsingItem() {
            return false;
        }
    }

    @BeforeAll
    static void startGame() throws ReflectiveOperationException {
        GameBootstrap.start();
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        unsafe = (Unsafe)unsafeField.get(null);
        level = (ServerLevel)unsafe.allocateInstance(ServerLevel.class);
        set(Level.class, RegistryAccess.class, level, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        // Tools of other mods are told apart through the loader, which does not run here: that option is off.
        Properties options = new Properties();
        options.setProperty(ToolKind.ID, "false");
        SettingsFile settings = new SettingsFile(Path.of("no-settings-file.properties"), options);
        set(FriendModules.class, SettingsFile.class, null, settings);
    }

    @BeforeEach
    void makeBorya() throws ReflectiveOperationException {
        this.borya = (BoryaEntity)unsafe.allocateInstance(IdleBorya.class);
        set(Entity.class, Level.class, this.borya, level);
        setNamed(WalkerEntity.class, "bagUnread", this.borya, new ArrayList<Tag>());
        // The first tick puts things on without a sound and without a game event.
        setNamed(Entity.class, "firstTick", this.borya, true);
        setNamed(Mob.class, "handItems", this.borya, NonNullList.withSize(2, ItemStack.EMPTY));
        this.dropChances = new float[]{2.0F, 0.085F};
        setNamed(Mob.class, "handDropChances", this.borya, this.dropChances);
        setNamed(WalkerEntity.class, "bag", this.borya, new BoryaSack());
        setNamed(BoryaEntity.class, "underCopy", this.borya, ItemStack.EMPTY);
    }

    private static void set(Class<?> owner, Class<?> type, Object target, Object value) throws ReflectiveOperationException {
        for (Field field : owner.getDeclaredFields()) {
            if (field.getType() == type) {
                field.setAccessible(true);
                field.set(target, value);
                return;
            }
        }
        throw new NoSuchFieldException(owner.getName() + ": " + type.getName());
    }

    private static void setNamed(Class<?> owner, String name, Object target, Object value)
        throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    /** What the game has written before savesUnderCopy: both hands with a non-empty entry and their chances. */
    private CompoundTag save() throws ReflectiveOperationException {
        CompoundTag tag = new CompoundTag();
        ListTag hands = new ListTag();
        ListTag chances = new ListTag();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            CompoundTag written = new CompoundTag();
            written.putString("id", BuiltInRegistries.ITEM.getKey(this.borya.getItemBySlot(slot).getItem()).toString());
            hands.add(written);
            chances.add(FloatTag.valueOf(this.dropChances[slot.getIndex()]));
        }
        tag.put("HandItems", hands);
        tag.put("HandDropChances", chances);
        call(BoryaEntity.class, "savesUnderCopy", tag);
        call(WalkerEntity.class, "writeBag", tag);
        return tag;
    }

    private void call(Class<?> owner, String name, CompoundTag tag) throws ReflectiveOperationException {
        Method method = owner.getDeclaredMethod(name, CompoundTag.class);
        method.setAccessible(true);
        method.invoke(this.borya, tag);
    }

    private static String savedHand(CompoundTag tag, int hand) {
        return tag.getList("HandItems", Tag.TAG_COMPOUND).getCompound(hand).getString("id");
    }

    private static float savedChance(CompoundTag tag, int hand) {
        return tag.getList("HandDropChances", Tag.TAG_FLOAT).getFloat(hand);
    }

    @Test
    void foodCopyIsInTheHandButNotInTheSave() throws ReflectiveOperationException {
        this.borya.bag().setItem(0, new ItemStack(Items.BREAD, 3));
        ItemStack copy = this.borya.holdsCopy(this.borya.bag().getItem(0));
        assertSame(copy, this.borya.getMainHandItem());
        assertEquals(1, copy.getCount());
        assertEquals(0.0F, this.dropChances[MAIN]);

        CompoundTag saved = this.save();
        assertEquals("", savedHand(saved, MAIN));
        assertEquals(2.0F, savedChance(saved, MAIN));
        assertEquals(1, saved.getList("Мешок", Tag.TAG_COMPOUND).size());
        assertSame(copy, this.borya.getMainHandItem());
    }

    @Test
    void afterEatingTheHandIsEmptyAndItsChanceIsBack() {
        ItemStack copy = this.borya.holdsCopy(new ItemStack(Items.BREAD));
        this.borya.putsCopyAway(copy);
        assertTrue(this.borya.getMainHandItem().isEmpty());
        assertEquals(2.0F, this.dropChances[MAIN]);
    }

    @Test
    void copySwappedIntoTheBagIsNotSavedAndIsTakenOut() throws ReflectiveOperationException {
        ItemStack copy = this.borya.holdsCopy(new ItemStack(Items.BREAD));
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        this.borya.bag().setItem(1, copy);
        this.borya.setItemInHand(InteractionHand.MAIN_HAND, sword);

        CompoundTag saved = this.save();
        assertEquals("minecraft:iron_sword", savedHand(saved, MAIN));
        assertEquals(2.0F, savedChance(saved, MAIN));
        assertTrue(saved.getList("Мешок", Tag.TAG_COMPOUND).isEmpty());

        this.borya.putsCopyAway(copy);
        assertTrue(this.borya.bag().isEmpty());
        assertSame(sword, this.borya.getMainHandItem());
        assertEquals(2.0F, this.dropChances[MAIN]);
    }

    @Test
    void realThingWithALeftoverChanceOfZeroIsSaved() throws ReflectiveOperationException {
        this.borya.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        this.borya.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
        assertEquals("minecraft:iron_sword", savedHand(this.save(), MAIN));
    }

    @Test
    void anOlderCopyDoesNotTakeAwayTheNewOne() {
        ItemStack older = this.borya.holdsCopy(new ItemStack(Items.BREAD));
        ItemStack newer = this.borya.holdsCopy(new ItemStack(Items.APPLE));
        this.borya.putsCopyAway(older);
        assertSame(newer, this.borya.getMainHandItem());
        this.borya.putsCopyAway(newer);
        assertTrue(this.borya.getMainHandItem().isEmpty());
    }

    @Test
    void shownFindIsNotSavedAndTheShieldUnderItIs() throws ReflectiveOperationException {
        ItemStack shield = new ItemStack(Items.SHIELD);
        this.borya.setItemInHand(InteractionHand.OFF_HAND, shield);
        this.borya.showsCopy(new ItemStack(Items.DIAMOND));
        assertTrue(this.borya.offHandHasCopy());

        CompoundTag saved = this.save();
        assertEquals("minecraft:shield", savedHand(saved, OFF));
        assertEquals(0.085F, savedChance(saved, OFF));

        this.borya.hidesCopy();
        assertSame(shield, this.borya.getOffhandItem());
        assertFalse(this.borya.offHandHasCopy());
    }
}
