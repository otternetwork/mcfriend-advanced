package net.donila.friend.box;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.mixin.ContainerLockAccess;
import net.donila.friend.mixin.ContainerLootAccess;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

// Что Боря считает своим хранилищем дома. Одно правило и для поиска (еда, руда, лишнее, блоки, дерево, саженцы,
// факелы), и для проверки на месте перед тем, как класть или брать: раньше одни дела смотрели ChestBlock, другие ещё
// и бочку, третьи ChestBlockEntity, и железный сундук (ironchest) не видел никто.
// Хранилище: сундук (кроме ловушки), бочка или любой другой блок, чей BlockEntity - Container хотя бы на 27 слотов
// (железные сундуки и подобные). Медный сундук Vanilla Backport (minecraft:copper_chest и окисленные) - ChestBlock,
// он сундук по тем же правилам; медный голем перекладывает из него вещи сам - Боря берёт и кладёт, проверяя сундук
// прямо перед переносом, как всегда. Комод Another Furniture - Container на 27 слотов, как бочка: тоже хранилище.
// Не хранилище: ловушки (у ironchest это не TrappedChestBlock, но они, как и ванильная, дают сигнал), запертые
// (LockCode), шалкеровые ящики (игрок уносит их с собой, уложенными в дорогу), шкатулка с вещами погибшего из
// Twilight Forest (её открывает только владелец), сундук, бочка и подобные с неразыгранной добычей (LootTable) в
// любой половине: чтение слотов разыграло бы её, а такой сундук ещё ничей. Меньше 27 слотов - воронки, раздатчики,
// печи, сундук из земли на 1 слот: не склад.
// Эти виды берутся через Container (container()). Хранилище модов, которое не Container, а только Forge
// IItemHandler (ящики Storage Drawers, хранилище Occultism, поставленный рюкзак), - вид HANDLER: container() для
// него вернёт null, класть и брать - через handler() (SlotStore). Такое хранилище: блок из тега
// mcfriend:item_storage или обработчик хотя бы на 27 слотов, как у Container; без мода, который даёт слоты, и при
// storage.itemHandlers=false его нет. Сигнал (Box.trapped) для него не важен: ящики с улучшением «редстоун» дают
// сигнал всегда, а открывать их Боре не надо.
// Блок из тега mcfriend:not_storage - не хранилище ни в каком виде: сейф Supplementaries (его открывает только
// хозяин или ключ), выходы сетей, через которые видно чужие сундуки (Tom's Simple Storage), - их содержимое
// иначе считалось бы второй раз; полки и цветочные ящики Another Furniture - то, что игрок выставил напоказ.
// Поставленный рюкзак Traveler's Backpack (mcfriend:travelers_backpacks) - тоже:
// мод сам ставит рюкзак погибшего игрока блоком на месте гибели (в том числе дома), и этот блок ничем не отличить
// от поставленного руками; через свой обработчик (StorageAccessWrapper) он уничтожает вещь улучшением «пустота»
// только при настоящем переносе, а simulate отвечает «влезет». Боря клал бы в рюкзак погибшего и брал из него.
// Блоки сетей AE2 и Refined Storage (дисководы, внешние хранилища, импортёры, интерфейсы) - тоже не хранилище:
// с сетью Боря работает своим путём (Ae2Module, RefinedStorageModule: энергия и права игрока), а их слоты -
// это вид на ту же сеть или на соседние сундуки, которые Боря и так видит.
public final class Storage {
    public static final int SLOTS = 27;
    public static final String ITEM_HANDLERS = "storage.itemHandlers";
    private static final String CASKET = "twilightforest:keepsake_casket";
    private static final String AE2 = "ae2";
    private static final String REFINED_STORAGE = "refinedstorage";
    private static final TagKey<Block> ITEM_STORAGE = TagKey.create(Registries.BLOCK, McFriend.id("item_storage"));
    private static final TagKey<Block> NOT_STORAGE = TagKey.create(Registries.BLOCK, McFriend.id("not_storage"));
    private static final List<Refined> POLICIES = new CopyOnWriteArrayList<>();
    private static final List<Read> READS = new CopyOnWriteArrayList<>();

    private Storage() {
    }

    public enum Kind {
        NONE,
        // Ванильный сундук и его потомки: двойной сундук - одно хранилище, крышка - blockEvent.
        CHEST,
        // Бочка: крышка - свойство OPEN блока.
        BARREL,
        // Любой другой Container на 27+ слотов (железные сундуки).
        CONTAINER,
        // Не Container, а слоты мода (ItemSlots): только через SlotStore, крышки и звука нет.
        HANDLER
    }

    public static void register() {
        FriendModules.define(ITEM_HANDLERS, "true");
    }

    // Своё чтение слотов для хранилищ мода (которых касается, решает which; первое подходящее): reader получает
    // блок и слоты лоадера и вернёт свои слоты (с label/mayPut/mayTake по API мода), те же или null - тогда это
    // место не хранилище (пульт, через который видно соседние ящики, - чтобы не считать их дважды).
    public static void slots(Predicate<BlockState> which, Reader reader) {
        READS.add(new Read(which, reader));
    }

    public interface Reader {
        ItemSlots read(BlockEntity entity, ItemSlots plain);
    }

    // Своё правило (что класть и брать) для хранилищ мода: которых касается, решает which. Первое подходящее;
    // без него - SlotStore.SAME_ITEM.
    public static void policy(Predicate<BlockState> which, SlotStore.Policy policy) {
        POLICIES.add(new Refined(which, policy));
    }

    public static Kind kind(Level level, BlockPos where) {
        Kind kind = opens(level, where);
        return kind != Kind.NONE && unopenedLoot(level, where) ? Kind.NONE : kind;
    }

    // То же, но и сундук с неразыгранной добычей: для тех, кто за ней и пришёл (VillagerHome). Чтение его слотов
    // добычу разыгрывает.
    public static Kind opens(Level level, BlockPos where) {
        BlockState state = level.getBlockState(where);
        if (!state.hasBlockEntity() || state.is(NOT_STORAGE) || network(state)) {
            return Kind.NONE;
        } else if (state.getBlock() instanceof ChestBlock) {
            return Box.trapped(state) || locked(level, where, state) ? Kind.NONE : Kind.CHEST;
        } else if (state.getBlock() instanceof BarrelBlock) {
            return Box.trapped(state) || locked(level.getBlockEntity(where)) ? Kind.NONE : Kind.BARREL;
        } else {
            BlockEntity entity = level.getBlockEntity(where);
            if (entity instanceof Container) {
                return !Box.trapped(state) && big(entity, state) && !locked(entity) ? Kind.CONTAINER : Kind.NONE;
            } else {
                return slots(entity, state) != null ? Kind.HANDLER : Kind.NONE;
            }
        }
    }

    public static boolean is(Level level, BlockPos where) {
        return kind(level, where) != Kind.NONE;
    }

    // Хранилище, куда класть и откуда брать, или null, если на этом месте его больше нет: проверять
    // прямо перед переносом (блок могли сломать, заменить, запереть).
    public static Container container(Level level, BlockPos where) {
        return is(level, where) ? Box.at(level, where) : null;
    }

    // Хранилище мода (HANDLER) на этом месте или null - так же прямо перед каждым переносом: блок и его слоты
    // берутся заново. Незагруженный чанк не грузим.
    public static SlotStore handler(Level level, BlockPos where) {
        if (!level.isLoaded(where)) {
            return null;
        }

        BlockState state = level.getBlockState(where);
        if (!state.hasBlockEntity() || state.is(NOT_STORAGE) || network(state) || state.getBlock() instanceof ChestBlock
            || state.getBlock() instanceof BarrelBlock) {
            return null;
        }

        BlockEntity entity = level.getBlockEntity(where);
        ItemSlots slots = entity instanceof Container ? null : slots(entity, state);
        return slots == null ? null : new SlotStore(level, where, slots, policy(state));
    }

    // Сколько на этом месте того, что подходит под fits, - в любом хранилище Бори (0, если его тут нет).
    public static int count(Level level, BlockPos where, Predicate<ItemStack> fits) {
        Container box = container(level, where);
        if (box != null) {
            return Box.count(box, fits);
        }

        SlotStore store = handler(level, where);
        return store == null ? 0 : store.count(fits);
    }

    public static boolean has(Level level, BlockPos where, Predicate<ItemStack> fits) {
        Container box = container(level, where);
        if (box != null) {
            return Box.has(box, fits);
        }

        SlotStore store = handler(level, where);
        return store != null && store.has(fits);
    }

    private static ItemSlots slots(BlockEntity entity, BlockState state) {
        if (entity == null || !FriendModules.option(ITEM_HANDLERS, true)) {
            return null;
        }

        // Сеть AE2 или Refined Storage - своим путём (Ae2Module, RefinedStorageModule), не как простые слоты.
        if (network(state)) {
            return null;
        }

        ItemSlots slots = read(entity, state, ItemSlots.of(entity));
        return slots != null && (state.is(ITEM_STORAGE) || slots.size() >= SLOTS) ? slots : null;
    }

    private static boolean network(BlockState state) {
        String namespace = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace();
        return namespace.equals(AE2) || namespace.equals(REFINED_STORAGE);
    }

    private static ItemSlots read(BlockEntity entity, BlockState state, ItemSlots plain) {
        if (plain == null) {
            return null;
        }

        for (Read read : READS) {
            if (read.which().test(state)) {
                return read.reader().read(entity, plain);
            }
        }

        return plain;
    }

    private static SlotStore.Policy policy(BlockState state) {
        for (Refined refined : POLICIES) {
            if (refined.which().test(state)) {
                return refined.policy();
            }
        }

        return SlotStore.SAME_ITEM;
    }

    private record Refined(Predicate<BlockState> which, SlotStore.Policy policy) {
    }

    private record Read(Predicate<BlockState> which, Reader reader) {
    }

    // Похоже ли на хранилище - для поиска дома: сундук (и ловушка), бочка, большой Container. Запертость и
    // ловушки не важны: важно, что тут живут.
    public static boolean looks(BlockGetter level, BlockPos where, BlockState state) {
        return state.getBlock() instanceof ChestBlock
            || state.getBlock() instanceof BarrelBlock
            || state.hasBlockEntity() && big(level.getBlockEntity(where), state);
    }

    private static boolean big(BlockEntity entity, BlockState state) {
        return entity instanceof Container box
            && box.getContainerSize() >= SLOTS
            && !(entity instanceof ShulkerBoxBlockEntity)
            && !BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(CASKET);
    }

    // Вторая половина двойного сундука или null, если он не двойной.
    public static BlockPos otherHalf(BlockPos where, BlockState state) {
        return state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
            ? where.relative(ChestBlock.getConnectedDirection(state))
            : null;
    }

    // Добыча может лежать в любой половине двойного сундука, а слоты читаются у обеих сразу.
    private static boolean unopenedLoot(Level level, BlockPos where) {
        BlockPos other = otherHalf(where, level.getBlockState(where));
        return unopenedLoot(level.getBlockEntity(where)) || other != null && unopenedLoot(level.getBlockEntity(other));
    }

    // Добыча ещё не разыграна (NBT LootTable): этот сундук никто не открывал. Поле читается, добыча не трогается.
    public static boolean unopenedLoot(BlockEntity entity) {
        return entity instanceof RandomizableContainerBlockEntity box
            && ((ContainerLootAccess)box).mcfriend$lootTable() != null;
    }

    // У двойного сундука замок может стоять на любой половине: ванильный сундук тогда не откроется целиком.
    private static boolean locked(Level level, BlockPos where, BlockState state) {
        BlockPos other = otherHalf(where, state);
        return locked(level.getBlockEntity(where)) || other != null && locked(level.getBlockEntity(other));
    }

    // Замок ванильный (NBT Lock): открывает только предмет с этим именем, а у Бори в руках его нет.
    public static boolean locked(BlockEntity entity) {
        return entity instanceof BaseContainerBlockEntity box && !((ContainerLockAccess)box).mcfriend$lockKey().unlocksWith(ItemStack.EMPTY);
    }
}
