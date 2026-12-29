package net.donila.friend.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Properties;
import net.donila.friend.GameBootstrap;
import net.donila.friend.module.FriendModules;
import net.donila.friend.settings.SettingsFile;
import net.donila.friend.skills.CurrentSkills;
import net.donila.friend.task.ItemSaves;
import net.donila.friend.task.ToolKind;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

/**
 * WalkerEntity.writeBag/readBag on a walker made without its constructor (that needs a running server): only his bag,
 * the list of unread entries and a level that knows the registries are filled in.
 */
class BagSaveTest {
    private static final String BAG = "Мешок";
    private static final String PLACE = "Место";
    private static Unsafe unsafe;
    private static ServerLevel level;

    /** The log line about moved entries names him; his real name is in entity data, made only by the constructor. */
    private static final class NamedWalker extends WalkerEntity {
        private NamedWalker() {
            super(null, null);
        }

        @Override
        public Component getName() {
            return Component.literal("Borya");
        }
    }

    @BeforeAll
    static void startGame() throws ReflectiveOperationException {
        GameBootstrap.start();
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        unsafe = (Unsafe)unsafeField.get(null);
        level = (ServerLevel)unsafe.allocateInstance(ServerLevel.class);
        RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        set(Level.class, RegistryAccess.class, level, registries);
        // Tools of other mods are told apart through the loader, which does not run here: that option is off.
        Properties options = new Properties();
        options.setProperty(ToolKind.ID, "false");
        SettingsFile settings = new SettingsFile(Path.of("no-settings-file.properties"), options);
        set(FriendModules.class, SettingsFile.class, null, settings);
    }

    @BeforeEach
    void newWorld() {
        CurrentSkills.newWorld();
    }

    private static void set(Class<?> owner, Class<?> type, Object target, Object value)
        throws ReflectiveOperationException {
        for (Field field : owner.getDeclaredFields()) {
            if (field.getType() == type) {
                field.setAccessible(true);
                field.set(target, value);
                return;
            }
        }
        throw new NoSuchFieldException(owner.getName() + ": " + type.getName());
    }

    private static WalkerEntity walker() throws ReflectiveOperationException {
        WalkerEntity walker = (WalkerEntity)unsafe.allocateInstance(NamedWalker.class);
        set(Entity.class, Level.class, walker, level);
        setNamed("bag", walker, new BoryaSack());
        setNamed("bagUnread", walker, new ArrayList<Tag>());
        return walker;
    }

    private static void setNamed(String name, WalkerEntity walker, Object value) throws ReflectiveOperationException {
        Field field = WalkerEntity.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(walker, value);
    }

    private static void call(String name, WalkerEntity walker, CompoundTag tag) throws ReflectiveOperationException {
        Method method = WalkerEntity.class.getDeclaredMethod(name, CompoundTag.class);
        method.setAccessible(true);
        method.invoke(walker, tag);
    }

    private static CompoundTag save(WalkerEntity walker) throws ReflectiveOperationException {
        CompoundTag tag = new CompoundTag();
        call("writeBag", walker, tag);
        return tag;
    }

    private static WalkerEntity load(CompoundTag tag) throws ReflectiveOperationException {
        WalkerEntity walker = walker();
        call("readBag", walker, tag);
        return walker;
    }

    private static ListTag entries(CompoundTag tag) {
        return tag.getList(BAG, Tag.TAG_COMPOUND);
    }

    private static int count(WalkerEntity walker, Item item) {
        int total = 0;
        for (int slot = 0; slot < walker.bag().getContainerSize(); slot++) {
            ItemStack stack = walker.bag().getItem(slot);
            total += stack.is(item) ? stack.getCount() : 0;
        }
        return total;
    }

    @Test
    void everySlotComesBackInItsPlace() throws ReflectiveOperationException {
        WalkerEntity before = walker();
        ItemStack wornPickaxe = new ItemStack(Items.IRON_PICKAXE);
        wornPickaxe.setDamageValue(17);
        before.bag().setItem(0, new ItemStack(Items.BREAD, 5));
        before.bag().setItem(4, new ItemStack(Items.DIAMOND, 64));
        before.bag().setItem(BoryaSack.PICKAXE, wornPickaxe);
        before.bag().setItem(BoryaSack.BLOCK_2, new ItemStack(Items.COBBLESTONE, 30));
        before.bag().setItem(BoryaSack.STOCK_SHIELD, new ItemStack(Items.SHIELD));

        WalkerEntity after = load(save(before));
        for (int slot = 0; slot < BoryaSack.ALL; slot++) {
            ItemStack expected = before.bag().getItem(slot);
            ItemStack actual = after.bag().getItem(slot);
            assertTrue(ItemStack.matches(expected, actual), "slot " + slot + ": " + expected + " became " + actual);
        }
        assertEquals(17, after.bag().getItem(BoryaSack.PICKAXE).getDamageValue());
    }

    @Test
    void thingsInSlotsNotYetUnlockedStayThere() throws ReflectiveOperationException {
        WalkerEntity before = walker();
        before.bag().setItem(20, new ItemStack(Items.EMERALD, 3));
        WalkerEntity after = load(save(before));
        assertTrue(after.bag().getItem(20).is(Items.EMERALD));
        assertEquals(3, count(after, Items.EMERALD));
    }

    @Test
    void saveWithoutABagGivesAnEmptyBag() throws ReflectiveOperationException {
        WalkerEntity walker = walker();
        walker.bag().setItem(0, new ItemStack(Items.BREAD));
        call("readBag", walker, new CompoundTag());
        assertTrue(walker.bag().isEmpty());
        assertTrue(entries(save(walker)).isEmpty());
    }

    @Test
    void entryWithoutAPlaceGoesToAFreeSlot() throws ReflectiveOperationException {
        WalkerEntity before = walker();
        before.bag().setItem(0, new ItemStack(Items.BREAD, 5));
        before.bag().setItem(1, new ItemStack(Items.DIAMOND, 2));
        CompoundTag saved = save(before);
        entries(saved).getCompound(0).remove(PLACE);
        WalkerEntity after = load(saved);
        assertEquals(5, count(after, Items.BREAD));
        assertTrue(after.bag().getItem(1).is(Items.DIAMOND));
    }

    @Test
    void twoEntriesOfOneSlotAreBothKept() throws ReflectiveOperationException {
        WalkerEntity before = walker();
        before.bag().setItem(0, new ItemStack(Items.BREAD, 5));
        before.bag().setItem(1, new ItemStack(Items.DIAMOND, 2));
        CompoundTag saved = save(before);
        entries(saved).getCompound(1).putByte(PLACE, (byte)0);
        WalkerEntity after = load(saved);
        assertTrue(after.bag().getItem(0).is(Items.BREAD));
        assertEquals(5, count(after, Items.BREAD));
        assertEquals(2, count(after, Items.DIAMOND));
    }

    @Test
    void thingOfARemovedModIsSavedAgainAsItWas() throws ReflectiveOperationException {
        WalkerEntity before = walker();
        before.bag().setItem(3, new ItemStack(Items.DIAMOND, 2));
        CompoundTag saved = save(before);
        entries(saved).getCompound(0).putString("id", "removedmod:gadget");
        WalkerEntity after = load(saved.copy());
        assertTrue(after.bag().isEmpty());
        assertEquals(saved, save(after));
    }

    @Test
    void weaponAndArmorOfARemovedModWaitInTheBag() throws ReflectiveOperationException {
        CompoundTag sword = ItemSaves.save(new ItemStack(Items.IRON_SWORD));
        CompoundTag boots = ItemSaves.save(new ItemStack(Items.IRON_BOOTS));
        sword.putString("id", "removedmod:sword");
        ListTag hands = new ListTag();
        hands.add(sword);
        hands.add(new CompoundTag());
        ListTag armor = new ListTag();
        armor.add(boots);
        CompoundTag saved = save(walker());
        saved.put("HandItems", hands);
        saved.put("ArmorItems", armor);

        WalkerEntity after = load(saved);
        call("keepUnreadEquipment", after, saved);
        CompoundTag savedAgain = save(after);
        assertEquals(1, entries(savedAgain).size());
        assertEquals(sword, entries(savedAgain).getCompound(0));

        entries(savedAgain).getCompound(0).putString("id", "minecraft:iron_sword");
        assertEquals(1, count(load(savedAgain), Items.IRON_SWORD));
    }

    @Test
    void whatDoesNotFitTheOldFriendsBagIsKeptInTheSave() throws ReflectiveOperationException {
        ListTag stored = new ListTag();
        for (int i = 0; i < 28; i++) {
            stored.add(ItemSaves.save(new ItemStack(Items.SADDLE)));
        }
        CompoundTag saved = new CompoundTag();
        saved.put("Bag", stored);

        FriendEntity friend = (FriendEntity)unsafe.allocateInstance(FriendEntity.class);
        set(Entity.class, Level.class, friend, level);
        set(FriendEntity.class, SimpleContainer.class, friend, new SimpleContainer(27));
        Field unreadField = FriendEntity.class.getDeclaredField("bagUnread");
        unreadField.setAccessible(true);
        unreadField.set(friend, new ArrayList<CompoundTag>());
        callFriend("readBag", friend, saved);
        assertEquals(27, friend.getBag().countItem(Items.SADDLE));

        CompoundTag savedAgain = new CompoundTag();
        callFriend("writeBag", friend, savedAgain);
        assertEquals(saved, savedAgain);
    }

    private static void callFriend(String name, FriendEntity friend, CompoundTag tag)
        throws ReflectiveOperationException {
        Method method = FriendEntity.class.getDeclaredMethod(name, CompoundTag.class);
        method.setAccessible(true);
        method.invoke(friend, tag);
    }

    @Test
    void stackOverItsLimitIsSplitWithoutLoss() throws ReflectiveOperationException {
        WalkerEntity before = walker();
        before.bag().setItem(0, new ItemStack(Items.DIAMOND, 64));
        before.bag().getItem(0).setCount(80);
        WalkerEntity after = load(save(before));
        assertEquals(80, count(after, Items.DIAMOND));
        for (int slot = 0; slot < BoryaSack.ALL; slot++) {
            assertTrue(after.bag().getItem(slot).getCount() <= 64, "slot " + slot);
        }
    }

    @Test
    void whatDoesNotFitIsKeptInTheSave() throws ReflectiveOperationException {
        // A new world opens 9 common slots; 12 saddles without a place: 9 lie in the bag, 3 wait in the save.
        WalkerEntity before = walker();
        for (int slot = 0; slot < 12; slot++) {
            before.bag().setItem(slot, new ItemStack(Items.SADDLE));
        }
        CompoundTag saved = save(before);
        for (int i = 0; i < 12; i++) {
            entries(saved).getCompound(i).remove(PLACE);
        }
        WalkerEntity after = load(saved);
        assertEquals(9, count(after, Items.SADDLE));
        assertEquals(12, entries(save(after)).size());
    }
}
