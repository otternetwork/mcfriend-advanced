package net.donila.friend.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.donila.friend.GameBootstrap;
import net.donila.friend.WithoutConstructor;
import net.donila.friend.module.FriendModules;
import net.donila.friend.settings.SettingsFile;
import net.donila.friend.skills.CurrentSkills;
import net.donila.friend.task.ItemSaves;
import net.donila.friend.task.ToolKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Borya's bag and his Curios jewelry from a 1.20.1 world, read by WalkerEntity on 1.21.1. */
class OldBagTest {
    private static final String BAG = "Мешок";
    private static final String PLACE = "Место";
    private static final String REMOVED = "removedmod:gadget";

    /** The log lines name him; his real name is in entity data, made only by the constructor. */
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
        // Tools of other mods are told apart through the loader, which does not run here: that option is off.
        Properties options = new Properties();
        options.setProperty(ToolKind.ID, "false");
        SettingsFile settings = new SettingsFile(Path.of("no-settings-file.properties"), options);
        for (Field field : FriendModules.class.getDeclaredFields()) {
            if (field.getType() == SettingsFile.class) {
                field.setAccessible(true);
                field.set(null, settings);
            }
        }
    }

    @BeforeEach
    void newWorld() {
        CurrentSkills.newWorld();
    }

    private static WalkerEntity walker() throws ReflectiveOperationException {
        WalkerEntity walker = WithoutConstructor.make(NamedWalker.class);
        WithoutConstructor.set(Entity.class, "level", walker, WithoutConstructor.level(0L));
        WithoutConstructor.set(WalkerEntity.class, "bag", walker, new BoryaSack());
        WithoutConstructor.set(WalkerEntity.class, "bagUnread", walker, new ArrayList<Tag>());
        return walker;
    }

    private static void call(String name, WalkerEntity walker, CompoundTag tag) throws ReflectiveOperationException {
        Method method = WalkerEntity.class.getDeclaredMethod(name, CompoundTag.class);
        method.setAccessible(true);
        method.invoke(walker, tag);
    }

    private static WalkerEntity load(CompoundTag tag) throws ReflectiveOperationException {
        WalkerEntity walker = walker();
        call("readBag", walker, tag);
        call("takeOldCurios", walker, tag);
        return walker;
    }

    private static ListTag saved(WalkerEntity walker) throws ReflectiveOperationException {
        CompoundTag tag = new CompoundTag();
        call("writeBag", walker, tag);
        return tag.getList(BAG, Tag.TAG_COMPOUND);
    }

    private static CompoundTag oldEntry(String id, int count) {
        CompoundTag stored = new CompoundTag();
        stored.putString("id", id);
        stored.putByte("Count", (byte)count);
        return stored;
    }

    private static CompoundTag inPlace(CompoundTag stored, int place) {
        stored.putByte(PLACE, (byte)place);
        return stored;
    }

    private static CompoundTag entityWithBag(CompoundTag... entries) {
        ListTag list = new ListTag();
        list.addAll(List.of(entries));
        CompoundTag entity = new CompoundTag();
        entity.put(BAG, list);
        return entity;
    }

    /** One slot type as Curios 5 for 1.20.1 saves it (CurioInventoryCapability.writeTag). */
    private static CompoundTag curioType(String type, CompoundTag... worn) {
        ListTag items = new ListTag();
        for (int slot = 0; slot < worn.length; slot++) {
            worn[slot].putInt("Slot", slot);
            items.add(worn[slot]);
        }

        CompoundTag stacks = new CompoundTag();
        stacks.putInt("Size", worn.length);
        stacks.put("Items", items);
        CompoundTag handler = new CompoundTag();
        handler.put("Stacks", stacks);
        CompoundTag curioType = new CompoundTag();
        curioType.putString("Identifier", type);
        curioType.put("StacksHandler", handler);
        return curioType;
    }

    private static void wear(CompoundTag entity, CompoundTag... curioTypes) {
        ListTag types = new ListTag();
        types.addAll(List.of(curioTypes));
        CompoundTag inventory = new CompoundTag();
        inventory.put("Curios", types);
        CompoundTag capabilities = new CompoundTag();
        capabilities.put("curios:inventory", inventory);
        entity.put("ForgeCaps", capabilities);
    }

    @Test
    void anUnreadableEntryLeavesTheOthersInTheirPlaces() throws ReflectiveOperationException {
        CompoundTag wornPickaxe = inPlace(oldEntry("minecraft:iron_pickaxe", 1), BoryaSack.PICKAXE);
        CompoundTag tag = new CompoundTag();
        tag.putInt("Damage", 17);
        wornPickaxe.put("tag", tag);
        CompoundTag unknown = inPlace(oldEntry(REMOVED, 12), 1);
        CompoundTag newForm = inPlace(ItemSaves.save(new ItemStack(Items.BREAD, 5)), 3);

        WalkerEntity borya = load(entityWithBag(
            inPlace(oldEntry("minecraft:diamond", 40), 0), unknown.copy(),
            inPlace(oldEntry("minecraft:scute", 3), 2), newForm.copy(), wornPickaxe
        ));
        assertTrue(ItemStack.matches(new ItemStack(Items.DIAMOND, 40), borya.bag().getItem(0)));
        assertTrue(borya.bag().getItem(1).isEmpty());
        assertTrue(ItemStack.matches(new ItemStack(Items.TURTLE_SCUTE, 3), borya.bag().getItem(2)));
        assertTrue(borya.bag().getItem(BoryaSack.PICKAXE).is(Items.IRON_PICKAXE));
        assertEquals(17, borya.bag().getItem(BoryaSack.PICKAXE).getDamageValue());

        ListTag again = saved(borya);
        assertEquals(5, again.size());
        assertTrue(again.contains(newForm));
        assertTrue(again.contains(unknown));
    }

    @Test
    void jewelryGoesToTheBagOnce() throws ReflectiveOperationException {
        CompoundTag entity = entityWithBag(inPlace(oldEntry("minecraft:diamond", 40), 0));
        wear(entity, curioType("ring", oldEntry("minecraft:gold_nugget", 1), oldEntry(REMOVED, 1)),
            curioType("necklace"), curioType("charm", oldEntry("minecraft:emerald", 1)));
        CompoundTag before = entity.copy();

        WalkerEntity borya = load(entity);
        assertEquals(before, entity);
        assertEquals(40, borya.bag().countItem(Items.DIAMOND));
        assertEquals(1, borya.bag().countItem(Items.GOLD_NUGGET));
        assertEquals(1, borya.bag().countItem(Items.EMERALD));
        ListTag again = saved(borya);
        assertEquals(4, again.size());
        assertTrue(again.contains(oldEntry(REMOVED, 1)));

        // The next save has no ForgeCaps, only the bag.
        CompoundTag next = new CompoundTag();
        next.put(BAG, again);
        assertEquals(again, saved(load(next)));
    }

    @Test
    void jewelryThatDoesNotFitWaitsInTheSave() throws ReflectiveOperationException {
        // A new world opens 9 common slots.
        CompoundTag[] saddles = new CompoundTag[9];
        for (int place = 0; place < saddles.length; place++) {
            saddles[place] = inPlace(oldEntry("minecraft:saddle", 1), place);
        }
        CompoundTag entity = entityWithBag(saddles);
        wear(entity, curioType("ring", oldEntry("minecraft:gold_nugget", 1)));

        WalkerEntity borya = load(entity);
        assertEquals(0, borya.bag().countItem(Items.GOLD_NUGGET));
        ListTag again = saved(borya);
        assertEquals(10, again.size());
        assertTrue(again.contains(ItemSaves.save(new ItemStack(Items.GOLD_NUGGET))));
    }

    @Test
    void curiosOfTheNewFormAreNotTaken() throws ReflectiveOperationException {
        CompoundTag entity = entityWithBag();
        wear(entity, curioType("ring", ItemSaves.save(new ItemStack(Items.GOLD_NUGGET))));
        assertTrue(load(entity).bag().isEmpty());
        assertTrue(load(new CompoundTag()).bag().isEmpty());
    }
}
