package net.donila.friend.box;

import java.lang.reflect.Method;
import java.util.Map;
import net.donila.friend.McFriend;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Поставленный рюкзак Sophisticated Backpacks (3.26 + Sophisticated Core 1.5; на 1.21.1 - NeoForge) как хранилище
// Бори. Только блок рюкзака (BackpackBlockEntity): рюкзак у игрока в руках, на спине или в Curios - предмет, а не блок, Storage его не
// видит никогда. Правила поверх слотов лоадера (Storage.slots), API мода - отражением и только чтение; переносит
// только SlotStore через обработчик мода (CachedFailedInsertInventoryHandler над входом-выходом рюкзака: его
// фильтры и запомненные слоты держит сам мод).
// - Класть - только к тому же предмету (общее правило SAME_ITEM) и только если в рюкзаке нет улучшения, которое
//   меняет то, что в него кладут: «пустота» (void, IOverflowResponseUpgrade/IInsertResponseUpgrade) уничтожает,
//   «сжатие» (compacting) превращает в блоки. Включено улучшение или выключено - не важно: игрок включит его снова.
// - Брать - не улучшения (UpgradeItemBase: запасные улучшения в самом рюкзаке - игрока) и не рюкзаки (BackpackItem:
//   Боре рюкзак носить нельзя). Сами установленные улучшения лежат в своём обработчике мода (UpgradeHandler), не в
//   слотах рюкзака, - их Боря не видит вовсе.
// - С улучшением «кормление» (feeding) рюкзак кормит игроков рядом: еду из него Боря не берёт и своей не считает.
// - Улучшение «бесконечность» (infinity) - бесконечный запас: такой рюкзак не считаем вовсе.
// Выключатель sophisticatedbackpacks.storage=false: рюкзак - по общему правилу ядра.
public final class PlacedBackpackModule implements FriendModule {
    private static final String ID = "sophisticatedbackpacks.storage";
    private static final String MOD = "sophisticatedbackpacks";
    private static final Object FAILED = new Object();
    private static Api api;
    private static boolean warned;

    public static void register() {
        FriendModules.register(ID, MOD, PlacedBackpackModule::new);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void init() {
        try {
            api = new Api();
        } catch (ReflectiveOperationException | LinkageError error) {
            McFriend.LOGGER.warn("Sophisticated Backpacks API unavailable, placed backpacks follow the generic rule",
                error);
            return;
        }

        Storage.slots(PlacedBackpackModule::backpackBlock, PlacedBackpackModule::read);
        McFriend.LOGGER.info("Sophisticated Backpacks storage rules ready");
    }

    private static boolean backpackBlock(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(MOD);
    }

    // Улучшения читаются заново при каждом Storage.handler, то есть прямо перед каждым переносом.
    private static ItemSlots read(BlockEntity entity, ItemSlots plain) {
        if (!api.backpack.isInstance(entity)) {
            return null;
        }

        Object wrapper = call(api.storageWrapper, entity);
        Object upgrades = wrapper == null || wrapper == FAILED ? FAILED : call(api.upgradeHandler, wrapper);
        Object installed = upgrades == FAILED || upgrades == null ? FAILED : call(api.slotWrappers, upgrades);
        if (!(installed instanceof Map<?, ?> bySlot)) {
            return null;
        }

        boolean changesInserted = false;
        boolean feeds = false;
        for (Object upgrade : bySlot.values()) {
            if (api.infinity.isInstance(upgrade)) {
                return null;
            }

            changesInserted |= api.overflowResponse.isInstance(upgrade) || api.insertResponse.isInstance(upgrade);
            feeds |= api.feeding.isInstance(upgrade);
        }

        return new Backpack(plain, !changesInserted, feeds);
    }

    // Вызов метода мода (только чтение); упал - FAILED и одно предупреждение в лог, рюкзак тогда не трогаем.
    private static Object call(Method method, Object target) {
        try {
            return method.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (!warned) {
                warned = true;
                McFriend.LOGGER.warn("Sophisticated Backpacks {} failed; such backpacks are left alone",
                    method.getName(), error);
            }
            return FAILED;
        }
    }

    // Слоты одного рюкзака: всё, кроме mayPut/mayTake, - прямо в обработчик мода.
    private record Backpack(ItemSlots plain, boolean putting, boolean feeds) implements ItemSlots {
        @Override
        public int size() {
            return this.plain.size();
        }

        @Override
        public ItemStack peek(int slot) {
            return this.plain.peek(slot);
        }

        @Override
        public int limit(int slot) {
            return this.plain.limit(slot);
        }

        @Override
        public ItemStack insert(int slot, ItemStack stack, boolean simulate) {
            return this.plain.insert(slot, stack, simulate);
        }

        @Override
        public ItemStack extract(int slot, int amount, boolean simulate) {
            return this.plain.extract(slot, amount, simulate);
        }

        @Override
        public boolean mayPut(int slot, ItemStack stack) {
            return this.putting;
        }

        @Override
        public boolean mayTake(int slot) {
            ItemStack there = this.plain.peek(slot);
            return !api.upgradeItem.isInstance(there.getItem())
                && !api.backpackItem.isInstance(there.getItem())
                && !(this.feeds && there.has(DataComponents.FOOD));
        }
    }

    // Нужные классы и методы модов (sophisticatedbackpacks и sophisticatedcore), найденные один раз.
    private static final class Api {
        final Class<?> backpack;
        final Class<?> backpackItem;
        final Class<?> upgradeItem;
        final Class<?> overflowResponse;
        final Class<?> insertResponse;
        final Class<?> feeding;
        final Class<?> infinity;
        final Method storageWrapper;
        final Method upgradeHandler;
        final Method slotWrappers;

        Api() throws ReflectiveOperationException {
            backpack = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackBlockEntity");
            backpackItem = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem");
            upgradeItem = core("upgrades.UpgradeItemBase");
            overflowResponse = core("upgrades.IOverflowResponseUpgrade");
            insertResponse = core("upgrades.IInsertResponseUpgrade");
            feeding = core("upgrades.feeding.FeedingUpgradeWrapper");
            infinity = core("upgrades.infinity.InfinityUpgradeItem$Wrapper");
            storageWrapper = backpack.getMethod("getStorageWrapper");
            upgradeHandler = core("api.IStorageWrapper").getMethod("getUpgradeHandler");
            slotWrappers = core("upgrades.UpgradeHandler").getMethod("getSlotWrappers");
        }

        private static Class<?> core(String suffix) throws ClassNotFoundException {
            return Class.forName("net.p3pp3rf1y.sophisticatedcore." + suffix);
        }
    }
}
