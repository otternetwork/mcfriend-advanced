package net.donila.friend.box;

import java.lang.reflect.Method;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Ящики Storage Drawers (13.x для 1.21.1) как хранилище Бори: свои правила поверх слотов лоадера (Storage.slots).
// Всё - по API самого мода и только чтение, через отражение (без мода сборка и игра те же). Переносит по-прежнему
// только SlotStore через обработчик мода.
// - Слоты: на Forge и NeoForge (DrawerItemHandler) 0 - виртуальный (пустой, кладёт «куда подойдёт»), 1..n - ящики
//   группы по getAccessibleDrawerSlots; на Fabric (DrawerStorageImpl, SlottedStorage) виртуального нет, 0..n-1 -
//   те же ящики. Который вид, видно по числу слотов (ящиков + 1 или ровно ящиков); другое число - не хранилище.
//   В виртуальный слот Боря не кладёт и из него не берёт.
// - Запертый ключом пустой ящик (LOCK_EMPTY) помнит свой предмет: label отдаёт его, и Боря кладёт туда этот
//   предмет, как и в ящик, где он уже лежит. Пустой незапертый ящик не трогает (правило рода SAME_ITEM).
// - «Пустота» (void): ящик принимает сверх вместимости и уничтожает лишнее. Боря кладёт только в оставшееся место
//   самого ящика (getRemainingCapacity; SlotStore и так не даёт больше limit - count), поэтому ни одна штука не
//   пропадает, а полный ящик с «пустотой» не получает ничего.
// - «Бесконечная раздача» (creative vending): не запас - не берём, не считаем, не кладём.
// - Пульт (controller), его выход (controller IO) и удлинитель (slave) показывают те же ящики, что стоят рядом:
//   они не хранилище, иначе содержимое считалось бы дважды (Grove складывает саженцы по всем хранилищам дома).
// - Ящики со сжатием (compacting): один запас виден в 2-3 слотах сразу (блок, слиток, самородок), счёт по слотам
//   его умножил бы - не хранилище.
// - Ящик с владельцем (личный ключ, personal key): хозяин его закрыл - не хранилище.
// - Ящики в рамке (framed) - те же классы, что и простые; отделка (trim) слотов не имеет.
// Выключатель storagedrawers.storage=false: ящики остаются хранилищем по общему правилу ядра (SAME_ITEM).
public final class StorageDrawersModule implements FriendModule {
    private static final String ID = "storagedrawers.storage";
    private static final String MOD = "storagedrawers";
    // Что вернёт call, если мод не ответил.
    private static final Object FAILED = new Object();
    private static Api api;
    private static boolean warned;

    public static void register() {
        FriendModules.register(ID, MOD, StorageDrawersModule::new);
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
            McFriend.LOGGER.warn("Storage Drawers API unavailable, drawers follow the generic storage rule", error);
            return;
        }

        Storage.slots(StorageDrawersModule::drawersBlock, StorageDrawersModule::read);
        McFriend.LOGGER.info("Storage Drawers storage rules ready");
    }

    private static boolean drawersBlock(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(MOD);
    }

    private static ItemSlots read(BlockEntity entity, ItemSlots plain) {
        if (!api.drawers.isInstance(entity) || api.compacting.isInstance(entity)) {
            return null;
        }

        Object owner = call(api.owner, entity);
        if (owner instanceof UUID || owner == FAILED || !(call(api.accessibleSlots, entity) instanceof int[] accessible)) {
            return null;
        }

        int first = plain.size() - accessible.length;
        return first == 0 || first == 1 ? new Drawers(entity, plain, first) : null;
    }

    // Ящик за слотом лоадера или null (виртуальный слот, ящика нет, мод не ответил). first - слот первого ящика.
    private static Object drawer(BlockEntity group, int slot, int first) {
        int index = slot - first;
        if (!(call(api.accessibleSlots, group) instanceof int[] accessible) || index < 0 || index >= accessible.length) {
            return null;
        }

        Object drawer = call(api.drawer, group, accessible[index]);
        return drawer == FAILED ? null : drawer;
    }

    private static boolean flag(Method method, Object target) {
        return Boolean.TRUE.equals(call(method, target));
    }

    // Вызов метода мода (только чтение); упал - FAILED и одно предупреждение в лог, ящик тогда не трогаем.
    private static Object call(Method method, Object target, Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (!warned) {
                warned = true;
                McFriend.LOGGER.warn("Storage Drawers {} failed; such drawers are left alone", method.getName(), error);
            }
            return FAILED;
        }
    }

    // Слоты одного блока ящиков: всё, кроме label/mayPut/mayTake, - прямо в обработчик мода.
    private record Drawers(BlockEntity group, ItemSlots plain, int first) implements ItemSlots {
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

        // Пустой запертый ящик держит свой предмет при нуле (getStoredItemPrototype), а обработчик показывает пусто.
        @Override
        public ItemStack label(int slot) {
            ItemStack there = this.plain.peek(slot);
            Object drawer = there.isEmpty() ? drawer(this.group, slot, this.first) : null;
            if (drawer == null || !flag(api.enabled, drawer) || flag(api.empty, drawer)) {
                return there;
            }

            return call(api.prototype, drawer) instanceof ItemStack prototype && !prototype.isEmpty()
                ? prototype.copyWithCount(1)
                : there;
        }

        @Override
        public boolean mayPut(int slot, ItemStack stack) {
            Object drawer = drawer(this.group, slot, this.first);
            if (drawer == null || !flag(api.enabled, drawer)) {
                return false;
            }

            Object attributes = call(api.attributes, drawer);
            if (attributes == FAILED || attributes == null || flag(api.vending, attributes)) {
                return false;
            }

            // С «пустотой» мод примет и сверх места - только в то место, что у ящика правда осталось.
            return !flag(api.voiding, attributes)
                || call(api.remaining, drawer) instanceof Integer remaining && remaining > 0;
        }

        @Override
        public boolean mayTake(int slot) {
            Object drawer = drawer(this.group, slot, this.first);
            Object attributes = drawer == null ? null : call(api.attributes, drawer);
            return attributes != null && attributes != FAILED && !flag(api.vending, attributes);
        }
    }

    // Нужные классы и методы мода (api.storage и block.tile), найденные один раз.
    private static final class Api {
        final Class<?> drawers;
        final Class<?> compacting;
        final Method owner;
        final Method accessibleSlots;
        final Method drawer;
        final Method prototype;
        final Method empty;
        final Method enabled;
        final Method remaining;
        final Method attributes;
        final Method voiding;
        final Method vending;

        Api() throws ReflectiveOperationException {
            Class<?> group = type("api.storage.IDrawerGroup");
            Class<?> drawerType = type("api.storage.IDrawer");
            Class<?> attributesType = type("api.storage.IDrawerAttributes");
            drawers = type("block.tile.BlockEntityDrawers");
            compacting = type("block.tile.BlockEntityDrawersComp");
            owner = type("api.storage.attribute.IProtectable").getMethod("getOwner");
            accessibleSlots = group.getMethod("getAccessibleDrawerSlots");
            drawer = group.getMethod("getDrawer", int.class);
            prototype = drawerType.getMethod("getStoredItemPrototype");
            empty = drawerType.getMethod("isEmpty");
            enabled = drawerType.getMethod("isEnabled");
            remaining = drawerType.getMethod("getRemainingCapacity");
            attributes = drawerType.getMethod("getAttributes");
            voiding = attributesType.getMethod("isVoid");
            vending = attributesType.getMethod("isUnlimitedVending");
        }

        private static Class<?> type(String suffix) throws ClassNotFoundException {
            return Class.forName("com.jaquadro.minecraft.storagedrawers." + suffix);
        }
    }
}
