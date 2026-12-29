package net.donila.friend.box;

import java.lang.reflect.Method;
import java.util.Set;
import net.donila.friend.McFriend;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Хранилища Mekanism (10.4 для 1.20.1, 10.7 для 1.21.1) по правилам Бори (Storage.slots).
// - Личный сундук и личная бочка (personal_chest, personal_barrel) заперты на владельца - не хранилище. Обработчик
//   предметов мода без стороны у них только для чтения: раньше Боря считал бы их запас, но взять не мог.
// - Ящики-корзины (bin) - один слот на тысячи штук одного предмета, как ящик Storage Drawers: блоки в теге
//   mcfriend:item_storage. Обработчик без стороны у Mekanism только для чтения, поэтому класть и брать - через слот
//   самой корзины (TileEntityBin.getBinSlot, BinInventorySlot.insertItem/extractItem как внешняя автоматизация):
//   пределы, замок и сохранение держит мод. Кладёт только в корзину, где уже лежит этот предмет или под него
//   заперто (замок помнит предмет при нуле - label отдаёт его; правило SAME_ITEM). Пустоты у корзин нет.
// - Творческая корзина - не запас (бесконечна, а пустая уничтожает вставленное автоматикой): не хранилище.
// Всё через отражение: без мода сборка и игра те же; если API не нашлось - одна строка в лог, и корзины - не
// хранилище. Выключатель mekanism.storage=false: корзины не хранилище, личные сундуки и бочки - всё равно нет.
public final class MekanismStorage implements FriendModule {
    private static final String ID = "mekanism.storage";
    private static final String MOD = "mekanism";
    private static final Set<String> PERSONAL = Set.of("personal_chest", "personal_barrel");
    private static final Set<String> BINS = Set.of("basic_bin", "advanced_bin", "elite_bin", "ultimate_bin");
    private static final String CREATIVE_BIN = "creative_bin";
    // Что вернёт call, если мод не ответил.
    private static final Object FAILED = new Object();
    private static Api api;
    private static boolean warned;

    public static void register() {
        FriendModules.register(ID, MOD, MekanismStorage::new);
        // Первое подходящее чтение решает (Storage.slots): корзины уже взял init, если модуль включён и API нашлось.
        // Всё остальное здесь - не хранилище: обработчик мода без стороны только для чтения, считать запас, который
        // нельзя взять, нельзя.
        Storage.slots(MekanismStorage::notStorage, (entity, plain) -> null);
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
            McFriend.LOGGER.warn("Mekanism bin API unavailable, bins are not used as storage", error);
            return;
        }

        Storage.slots(MekanismStorage::bin, MekanismStorage::read);
        McFriend.LOGGER.info("Mekanism storage rules ready");
    }

    private static String path(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return MOD.equals(id.getNamespace()) ? id.getPath() : "";
    }

    private static boolean notStorage(BlockState state) {
        String path = path(state);
        return PERSONAL.contains(path) || CREATIVE_BIN.equals(path) || BINS.contains(path);
    }

    private static boolean bin(BlockState state) {
        return BINS.contains(path(state));
    }

    private static ItemSlots read(BlockEntity entity, ItemSlots plain) {
        if (!api.tile.isInstance(entity)) {
            return null;
        }

        Object modSlot = call(api.binSlot, entity);
        return modSlot == FAILED || modSlot == null ? null : new Bin(modSlot);
    }

    // Вызов метода мода; упал - FAILED и одно предупреждение в лог, корзину тогда не трогаем.
    private static Object call(Method method, Object target, Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (!warned) {
                warned = true;
                McFriend.LOGGER.warn("Mekanism bin {} failed; such bins are left alone", method.getName(), error);
            }
            return FAILED;
        }
    }

    private static ItemStack stack(Object value) {
        return value instanceof ItemStack stack ? stack : ItemStack.EMPTY;
    }

    // Единственный слот корзины: всё - в BinInventorySlot мода.
    private record Bin(Object modSlot) implements ItemSlots {
        @Override
        public int size() {
            return 1;
        }

        @Override
        public ItemStack peek(int slot) {
            return stack(call(api.getStack, this.modSlot));
        }

        @Override
        public int limit(int slot) {
            return call(api.limit, this.modSlot, this.peek(slot)) instanceof Integer limit ? limit : 0;
        }

        @Override
        public ItemStack insert(int slot, ItemStack stack, boolean simulate) {
            Object left = call(api.insert, this.modSlot, stack, api.action(simulate), api.external);
            return left == FAILED ? stack : stack(left);
        }

        @Override
        public ItemStack extract(int slot, int amount, boolean simulate) {
            return stack(call(api.extract, this.modSlot, amount, api.action(simulate), api.external));
        }

        // Пустая запертая корзина помнит свой предмет (getLockStack), а слот показывает пусто.
        @Override
        public ItemStack label(int slot) {
            ItemStack there = this.peek(slot);
            if (!there.isEmpty() || !Boolean.TRUE.equals(call(api.locked, this.modSlot))) {
                return there;
            }

            ItemStack lock = stack(call(api.lockStack, this.modSlot));
            return lock.isEmpty() ? there : lock.copyWithCount(1);
        }
    }

    // Нужные классы и методы мода, найденные один раз.
    private static final class Api {
        final Class<?> tile;
        final Method binSlot;
        final Method getStack;
        final Method limit;
        final Method insert;
        final Method extract;
        final Method locked;
        final Method lockStack;
        final Object execute;
        final Object simulate;
        final Object external;

        Api() throws ReflectiveOperationException {
            Class<?> slotType = Class.forName("mekanism.api.inventory.IInventorySlot");
            Class<?> binSlotType = Class.forName("mekanism.common.inventory.slot.BinInventorySlot");
            Class<?> actionType = Class.forName("mekanism.api.Action");
            Class<?> automationType = Class.forName("mekanism.api.AutomationType");
            tile = Class.forName("mekanism.common.tile.TileEntityBin");
            binSlot = tile.getMethod("getBinSlot");
            getStack = slotType.getMethod("getStack");
            limit = slotType.getMethod("getLimit", ItemStack.class);
            insert = slotType.getMethod("insertItem", ItemStack.class, actionType, automationType);
            extract = slotType.getMethod("extractItem", int.class, actionType, automationType);
            locked = binSlotType.getMethod("isLocked");
            lockStack = binSlotType.getMethod("getLockStack");
            execute = actionType.getField("EXECUTE").get(null);
            simulate = actionType.getField("SIMULATE").get(null);
            external = automationType.getField("EXTERNAL").get(null);
        }

        Object action(boolean simulated) {
            return simulated ? this.simulate : this.execute;
        }
    }
}
