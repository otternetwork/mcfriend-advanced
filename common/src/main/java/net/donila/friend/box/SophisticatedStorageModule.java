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

// Сундуки, бочки Sophisticated Storage (1.6 + Sophisticated Core 1.5; на 1.21.1 - только NeoForge) как хранилище
// Бори. Они не Container, а слоты мода (обработчик входа-выхода хранилища, getExternalItemHandler(null)): его
// фильтры (улучшение «фильтр»), запомненные слоты и замок (инструмент хранилища: класть только то, что уже лежит)
// держит сам мод, а Боря кладёт только к тому же предмету (SAME_ITEM). Правила поверх слотов лоадера
// (Storage.slots), API мода - отражением и только чтение; переносит только SlotStore.
// - Не хранилище: всё, что не StorageBlockEntity, - пульт (controller), его входы и выходы (storage_input/_output/
//   _io), связь (storage_link) и соединители: через них видно те же сундуки, содержимое считалось бы дважды.
//   Шалкер мода - как ванильный: его уносят с собой. Вторая половина двойного сундука показывает слоты первой
//   (isMainChest), хранилище - только главная. Связанное хранилище (linked storage, общее содержимое на несколько
//   блоков, getLinkedStorageEndpointData) - тоже нет: тот же запас на нескольких местах. Связанные хранилища есть
//   с Sophisticated Storage 1.6.0 (1.21.1) и 1.5.0 (1.20.1); в более старых нет ни их, ни этого метода.
// - Улучшение «сжатие» (compression) показывает один запас в нескольких слотах (блок, слиток, самородок),
//   «бесконечность» (infinity) - бесконечный запас: такое хранилище не считаем вовсе.
// - Класть - только если нет улучшения, которое меняет то, что кладут: «пустота» (void) уничтожает, «уплотнение»
//   (compacting) превращает в блоки (IOverflowResponseUpgrade/IInsertResponseUpgrade). Включено оно или нет - не
//   важно: игрок включит его снова.
// - Брать - не улучшения (запасные улучшения в самом сундуке - игрока), с «кормлением» (feeding) - не еду (её
//   хранилище отдаёт игрокам рядом), и только то, что выпускает фильтр мода (simulate extract).
// У Sophisticated Storage нет хозяина хранилища: запирать от других игроков нечем.
// API мода не нашлось (другая версия) - его блоки не хранилище вовсе: по общему правилу Боря положил бы в сундук
// с «пустотой» или «уплотнением».
// Выключатель sophisticatedstorage.storage=false: хранилища мода - по общему правилу ядра.
public final class SophisticatedStorageModule implements FriendModule {
    private static final String ID = "sophisticatedstorage.storage";
    private static final String MOD = "sophisticatedstorage";
    private static final Object FAILED = new Object();
    private static Api api;
    private static boolean warned;

    public static void register() {
        FriendModules.register(ID, MOD, SophisticatedStorageModule::new);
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
            McFriend.LOGGER.warn("Sophisticated Storage API unavailable, its storages are left alone", error);
            Storage.slots(SophisticatedStorageModule::storageBlock, (entity, plain) -> null);
            return;
        }

        Storage.slots(SophisticatedStorageModule::storageBlock, SophisticatedStorageModule::read);
        McFriend.LOGGER.info("Sophisticated Storage storage rules ready");
    }

    private static boolean storageBlock(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(MOD);
    }

    // Улучшения читаются заново при каждом Storage.handler, то есть прямо перед каждым переносом.
    private static ItemSlots read(BlockEntity entity, ItemSlots plain) {
        if (!api.storage.isInstance(entity) || api.shulker.isInstance(entity)) {
            return null;
        }

        if (api.chest.isInstance(entity) && !Boolean.TRUE.equals(call(api.mainChest, entity))) {
            return null;
        }

        if (api.linked != null && call(api.linked, entity) != null) {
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
            if (api.compression.isInstance(upgrade) || api.infinity.isInstance(upgrade)) {
                return null;
            }

            changesInserted |= api.overflowResponse.isInstance(upgrade) || api.insertResponse.isInstance(upgrade);
            feeds |= api.feeding.isInstance(upgrade);
        }

        return new Stored(plain, !changesInserted, feeds);
    }

    // Вызов метода мода (только чтение); упал - FAILED и одно предупреждение в лог, хранилище тогда не трогаем.
    private static Object call(Method method, Object target) {
        try {
            return method.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (!warned) {
                warned = true;
                McFriend.LOGGER.warn("Sophisticated Storage {} failed; such storages are left alone",
                    method.getName(), error);
            }
            return FAILED;
        }
    }

    // Слоты одного хранилища: всё, кроме mayPut/mayTake, - прямо в обработчик мода.
    private record Stored(ItemSlots plain, boolean putting, boolean feeds) implements ItemSlots {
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
                && !(this.feeds && there.has(DataComponents.FOOD))
                && !this.plain.extract(slot, 1, true).isEmpty();
        }
    }

    // Нужные классы и методы модов (sophisticatedstorage и sophisticatedcore), найденные один раз.
    private static final class Api {
        final Class<?> storage;
        final Class<?> shulker;
        final Class<?> chest;
        final Class<?> upgradeItem;
        final Class<?> overflowResponse;
        final Class<?> insertResponse;
        final Class<?> feeding;
        final Class<?> compression;
        final Class<?> infinity;
        final Method mainChest;
        final Method linked; // null: версия мода без связанных хранилищ
        final Method storageWrapper;
        final Method upgradeHandler;
        final Method slotWrappers;

        Api() throws ReflectiveOperationException {
            storage = own("block.StorageBlockEntity");
            shulker = own("block.ShulkerBoxBlockEntity");
            chest = own("block.ChestBlockEntity");
            compression = own("upgrades.compression.CompressionUpgradeItem$Wrapper");
            upgradeItem = core("upgrades.UpgradeItemBase");
            overflowResponse = core("upgrades.IOverflowResponseUpgrade");
            insertResponse = core("upgrades.IInsertResponseUpgrade");
            feeding = core("upgrades.feeding.FeedingUpgradeWrapper");
            infinity = core("upgrades.infinity.InfinityUpgradeItem$Wrapper");
            mainChest = chest.getMethod("isMainChest");
            linked = optional(storage, "getLinkedStorageEndpointData");
            storageWrapper = storage.getMethod("getStorageWrapper");
            upgradeHandler = core("api.IStorageWrapper").getMethod("getUpgradeHandler");
            slotWrappers = core("upgrades.UpgradeHandler").getMethod("getSlotWrappers");
        }

        private static Method optional(Class<?> owner, String name) {
            try {
                return owner.getMethod(name);
            } catch (NoSuchMethodException absent) {
                return null;
            }
        }

        private static Class<?> own(String suffix) throws ClassNotFoundException {
            return Class.forName("net.p3pp3rf1y.sophisticatedstorage." + suffix);
        }

        private static Class<?> core(String suffix) throws ClassNotFoundException {
            return Class.forName("net.p3pp3rf1y.sophisticatedcore." + suffix);
        }
    }
}
