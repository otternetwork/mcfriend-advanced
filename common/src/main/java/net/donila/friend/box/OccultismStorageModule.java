package net.donila.friend.box;

import java.lang.reflect.Method;
import net.donila.friend.McFriend;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Пространственное хранилище Occultism (1.21.1, только NeoForge) как хранилище Бори: контроллер (storage_controller)
// и стабильная червоточина (stable_wormhole), которая открывает тот же контроллер издалека. Правила поверх слотов
// лоадера (Storage.slots, Storage.policy), API мода - отражением и только чтение; переносит только SlotStore через
// обработчик мода (StorageControllerMapItemStackHandler: слоты - только вид, один слот на вид предмета, insertItem
// кладёт к своему виду в любом слоте, общий предел - maxTotalItemCount).
// - Хранилище принимает любой предмет, не только тот, что уже есть: пустой слот - тоже место (своё правило рода
//   вместо SAME_ITEM). Сначала предмет идёт к своим (SlotStore кладёт сперва в слоты с ним), потом в пустой.
// - Чего контроллер не берёт (isBlacklisted: сам блок контроллера, пульт хранилища), Боря туда не кладёт:
//   обработчик мода этот запрет не проверяет.
// - Вместимость - стабилизаторы (каждый ярус добавляет слоты): её держит сам обработчик (слоты сверх предела не
//   принимают), Боря видит её через simulate.
// - Опустевший слот мод освобождает под другой вид: SlotStore каждый раз смотрит слот заново, а остаток, если мешок
//   принял меньше, отдаёт в хранилище куда оно примет, а не только в тот же слот.
// - Червоточина показывает содержимое своего контроллера: если контроллер в том же мире ближе MIRROR блоков, он сам
//   найдётся при поиске по дому, и червоточина тогда не хранилище - иначе одно содержимое считалось бы дважды.
// Выключатель occultism.storage=false: контроллер и червоточина - по общему правилу ядра (только к тому же предмету).
public final class OccultismStorageModule implements FriendModule {
    private static final String ID = "occultism.storage";
    private static final String MOD = "occultism";
    // Поиск хранилищ дома идёт в квадрате 49 блоков вокруг центра дома: дальше двух его половин контроллер и
    // червоточина в одном поиске не встретятся.
    private static final int MIRROR = 48;
    private static final Object FAILED = new Object();
    private static Api api;
    private static boolean warned;

    // Любой предмет - в пустой слот или к такому же; брать - откуда угодно.
    private static final SlotStore.Policy ANY_ITEM = new SlotStore.Policy() {
        @Override
        public boolean mayPut(ItemStack there, ItemStack stack) {
            return there.isEmpty() || ItemStack.isSameItemSameComponents(there, stack);
        }

        @Override
        public boolean mayTake(ItemStack there) {
            return true;
        }
    };

    public static void register() {
        FriendModules.register(ID, MOD, OccultismStorageModule::new);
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
            McFriend.LOGGER.warn("Occultism storage API unavailable, its storage follows the generic rule", error);
            return;
        }

        Storage.slots(OccultismStorageModule::storageBlock, OccultismStorageModule::read);
        Storage.policy(OccultismStorageModule::storageBlock, ANY_ITEM);
        McFriend.LOGGER.info("Occultism storage rules ready");
    }

    private static boolean storageBlock(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(MOD);
    }

    private static ItemSlots read(BlockEntity entity, ItemSlots plain) {
        if (api.controller.isInstance(entity)) {
            return new Controller(entity, plain);
        } else if (!api.proxy.isInstance(entity) || entity.getLevel() == null) {
            return null;
        }

        Object linked = call(api.linkedPosition, entity);
        if (linked == null || linked == FAILED
            || !(call(api.dimension, linked) instanceof ResourceKey<?> dimension)
            || !(call(api.position, linked) instanceof BlockPos controllerAt)) {
            return null;
        } else if (dimension.equals(entity.getLevel().dimension()) && near(controllerAt, entity.getBlockPos())) {
            return null;
        }

        Object controller = call(api.linkedController, entity);
        return api.controller.isInstance(controller) ? new Controller(controller, plain) : null;
    }

    private static boolean near(BlockPos controllerAt, BlockPos wormholeAt) {
        return Math.abs(controllerAt.getX() - wormholeAt.getX()) <= MIRROR
            && Math.abs(controllerAt.getY() - wormholeAt.getY()) <= MIRROR
            && Math.abs(controllerAt.getZ() - wormholeAt.getZ()) <= MIRROR;
    }

    // Вызов метода мода (только чтение); упал - FAILED и одно предупреждение в лог, хранилище тогда не трогаем.
    private static Object call(Method method, Object target, Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (!warned) {
                warned = true;
                McFriend.LOGGER.warn("Occultism {} failed; such storage is left alone", method.getName(), error);
            }
            return FAILED;
        }
    }

    // Слоты контроллера (своего или того, что за червоточиной): всё, кроме mayPut, - прямо в обработчик мода.
    private record Controller(Object controller, ItemSlots plain) implements ItemSlots {
        // Две червоточины к одному далёкому контроллеру - один запас.
        @Override
        public Object inventory() {
            return this.controller;
        }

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
            return Boolean.FALSE.equals(call(api.blacklisted, this.controller, stack));
        }
    }

    // Нужные классы и методы мода (api.common), найденные один раз.
    private static final class Api {
        final Class<?> controller;
        final Class<?> proxy;
        final Method blacklisted;
        final Method linkedPosition;
        final Method linkedController;
        final Method dimension;
        final Method position;

        Api() throws ReflectiveOperationException {
            controller = type("blockentity.IStorageController");
            proxy = type("blockentity.IStorageControllerProxy");
            Class<?> globalPos = type("data.GlobalBlockPos");
            blacklisted = controller.getMethod("isBlacklisted", ItemStack.class);
            linkedPosition = proxy.getMethod("getLinkedStorageControllerPosition");
            linkedController = proxy.getMethod("getLinkedStorageController");
            dimension = globalPos.getMethod("getDimensionKey");
            position = globalPos.getMethod("getPos");
        }

        private static Class<?> type(String suffix) throws ClassNotFoundException {
            return Class.forName("com.klikli_dev.occultism.api.common." + suffix);
        }
    }
}
