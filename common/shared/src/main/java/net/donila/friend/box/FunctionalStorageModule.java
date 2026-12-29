package net.donila.friend.box;

import java.lang.reflect.Method;
import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Ящики Functional Storage (1.2.14 для 1.20.1, 1.5 для 1.21.1 - только NeoForge) как хранилище Бори, как и ящики Storage Drawers:
// свои правила поверх слотов лоадера (Storage.slots), API мода - отражением и только чтение; переносит только
// SlotStore через обработчик мода (BigInventoryHandler). Ящиков в блоке 1, 2 или 4 - меньше 27 слотов, поэтому
// блоки ящиков (деревянные и в рамке) внесены в тег mcfriend:item_storage.
// - Слоты 0..n-1 - ящики (getStoredStacks), у ящика с «пустотой» есть ещё слот n: пустой, принимает что угодно и
//   уничтожает. Боря кладёт только к тому же предмету (SAME_ITEM), поэтому в слот n не кладёт никогда.
// - Запертый (locked) пустой ящик помнит свой предмет (BigStack.getStack при нуле): label отдаёт его, и Боря кладёт
//   туда этот предмет. Пустой незапертый ящик не трогает.
// - «Пустота» (void): ящик принимает сверх вместимости и уничтожает лишнее. SlotStore даёт не больше limit - count,
//   поэтому ни одна штука не пропадает, а полный ящик с «пустотой» не получает ничего.
// - «Творческое» улучшение (creative): бесконечный запас - не берём, не считаем, не кладём.
// - Пульт (storage controller), его удлинители (controller extension) показывают те же ящики, что рядом, ящик края
//   (ender drawer) - общий запас на несколько мест, ящики со сжатием (compacting) - один запас в 2-3 слотах сразу:
//   не хранилище (иначе содержимое считалось бы дважды). Они же в теге mcfriend:not_storage.
// - Оружейный шкаф (armory cabinet) - по общему правилу ядра.
// API мода не нашлось (другая версия) - его блоки не хранилище вовсе: по общему правилу Боря брал бы из творческого
// ящика и считал бы запас ящиков со сжатием и ящика края.
// Выключатель functionalstorage.storage=false: ящики - по общему правилу ядра (SAME_ITEM).
public final class FunctionalStorageModule implements FriendModule {
    private static final String ID = "functionalstorage.storage";
    private static final String MOD = "functionalstorage";
    private static final Object FAILED = new Object();
    private static Api api;
    private static boolean warned;

    public static void register() {
        FriendModules.register(ID, MOD, FunctionalStorageModule::new);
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
            McFriend.LOGGER.warn("Functional Storage API unavailable, its drawers are left alone", error);
            Storage.slots(FunctionalStorageModule::drawersBlock, (entity, plain) -> null);
            return;
        }

        Storage.slots(FunctionalStorageModule::drawersBlock, FunctionalStorageModule::read);
        McFriend.LOGGER.info("Functional Storage storage rules ready");
    }

    private static boolean drawersBlock(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(MOD);
    }

    private static ItemSlots read(BlockEntity entity, ItemSlots plain) {
        if (api.drawer.isInstance(entity)) {
            return new Drawers(entity, plain);
        }

        return api.armory.isInstance(entity) ? plain : null;
    }

    // Обработчик ящиков блока или null, если мод не ответил.
    private static Object handler(BlockEntity drawers) {
        Object handler = call(api.handler, drawers);
        return handler == FAILED ? null : handler;
    }

    private static boolean flag(Method method, Object target) {
        return Boolean.TRUE.equals(call(method, target));
    }

    // Вызов метода мода (только чтение); упал - FAILED и одно предупреждение в лог, ящик тогда не трогаем.
    private static Object call(Method method, Object target) {
        try {
            return method.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (!warned) {
                warned = true;
                McFriend.LOGGER.warn("Functional Storage {} failed; such drawers are left alone", method.getName(), error);
            }
            return FAILED;
        }
    }

    // Слоты одного блока ящиков: всё, кроме label/mayPut/mayTake, - прямо в обработчик мода.
    private record Drawers(BlockEntity group, ItemSlots plain) implements ItemSlots {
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

        // Пустой запертый ящик держит свой предмет при нуле (BigStack.getStack), а обработчик показывает пусто.
        @Override
        public ItemStack label(int slot) {
            ItemStack there = this.plain.peek(slot);
            Object handler = there.isEmpty() ? handler(this.group) : null;
            if (handler == null || !flag(api.locked, handler)
                || !(call(api.storedStacks, handler) instanceof List<?> stacks) || slot < 0 || slot >= stacks.size()) {
                return there;
            }

            return call(api.stack, stacks.get(slot)) instanceof ItemStack kept && !kept.isEmpty()
                ? kept.copyWithCount(1)
                : there;
        }

        @Override
        public boolean mayPut(int slot, ItemStack stack) {
            return this.stocked();
        }

        @Override
        public boolean mayTake(int slot) {
            return this.stocked();
        }

        // Обычный запас: мод ответил, и ящик не «творческий».
        private boolean stocked() {
            Object handler = handler(this.group);
            return handler != null && call(api.creative, handler) instanceof Boolean creative && !creative;
        }
    }

    // Нужные классы и методы мода (block.tile и inventory), найденные один раз.
    private static final class Api {
        final Class<?> drawer;
        final Class<?> armory;
        final Method handler;
        final Method locked;
        final Method creative;
        final Method storedStacks;
        final Method stack;

        Api() throws ReflectiveOperationException {
            Class<?> big = type("inventory.BigInventoryHandler");
            drawer = type("block.tile.DrawerTile");
            armory = type("block.tile.ArmoryCabinetTile");
            handler = drawer.getMethod("getHandler");
            locked = big.getMethod("isLocked");
            creative = big.getMethod("isCreative");
            storedStacks = big.getMethod("getStoredStacks");
            stack = type("inventory.BigInventoryHandler$BigStack").getMethod("getStack");
        }

        private static Class<?> type(String suffix) throws ClassNotFoundException {
            return Class.forName("com.buuz135.functionalstorage." + suffix);
        }
    }
}
