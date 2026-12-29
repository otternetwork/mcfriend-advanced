package net.donila.friend.task;

import net.donila.friend.McFriend;
import net.donila.friend.box.Storage;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Какая печь для Бори печка: ванильные печь, коптильня и плавильная печь, печи других модов на их блок-сущностях
 * (наследники FurnaceBlockEntity, SmokerBlockEntity, BlastFurnaceBlockEntity на блоке AbstractFurnaceBlock) и печи
 * Iron Furnaces в обычном режиме. У всех слоты как у ванильной: 0 - сырьё, 1 - топливо, 2 - готовое. Наследник
 * AbstractFurnaceBlockEntity со своим типом рецептов не берётся: что он жарит, снаружи не узнать. Любую печь
 * исключает тег {@code mcfriend:not_furnace}. Что печь жарит быстрее или медленнее обычной - не важно, Боря ждёт по
 * самой печке.
 *
 * <p>Iron Furnaces (ironfurnaces, Forge 1.20.1 и NeoForge 1.21.1): блок - не AbstractFurnaceBlock, блок-сущность -
 * не AbstractFurnaceBlockEntity, а свой WorldlyContainer: 0-2 как у ванильной печи, 3 - красное дополнение
 * (плавильное или коптильное: другой тип рецептов), 4 - зелёное (скорость или топливо), 5 - синее (фабрика или
 * генератор: печь уже не печь), 6 - топливо генератора. Боря берёт её, только когда она жарит как обычная печь:
 * красного и синего дополнения нет (слоты пусты и в NBT {@code Augment} нули), автоввод и автовывод выключены
 * ({@code AutoIO}: иначе она сама тянет и раздаёт вещи), красный сигнал не нужен ({@code Redstone}). Зелёное можно.
 * Чего-то из этого не нашлось - печь не его. Классы мода - через отражение, без мода всё как было; не нашлись - одна
 * строка в лог, и печи мода не берутся. Выключатель ironfurnaces.furnaces=false.
 */
public final class AnyFurnace {
    public static final String ID = "ironfurnaces.furnaces";
    private static final String MOD = "ironfurnaces";
    private static final TagKey<Block> NOT_FURNACE = TagKey.create(Registries.BLOCK, McFriend.id("not_furnace"));
    private static final int RED_AUGMENT = 3;
    private static final int BLUE_AUGMENT = 5;
    private static IronFurnaces ironFurnaces;
    private static boolean lookedUp;

    private AnyFurnace() {
    }

    public static void register() {
        FriendModules.define(ID, "true");
    }

    /** Блок может быть печкой (для поиска по секциям): блок-сущность тут не смотрится, её проверяет {@link #at}. */
    static boolean block(BlockState state) {
        Block block = state.getBlock();
        if (!(block instanceof AbstractFurnaceBlock) && !ironFurnaceBlock(block)) {
            return false;
        }

        return !state.is(NOT_FURNACE);
    }

    /**
     * Печка в p, которая жарит рецептами одного из kinds, как обычная печь; null - нет или заперта (NBT Lock, как у
     * сундука). Кому важно, пропала печка или заперта, - {@link #locked} или {@link #look}.
     */
    static Container at(Level world3, BlockPos p, RecipeType<?>... kinds) {
        Container furnace = look(world3, p, kinds);
        return furnace instanceof BlockEntity entity && Storage.locked(entity) ? null : furnace;
    }

    /** Печка в p заперта: она на месте, но Боря в неё не кладёт и из неё не берёт. */
    static boolean locked(Level world3, BlockPos p) {
        return p != null && block(world3.getBlockState(p)) && Storage.locked(world3.getBlockEntity(p));
    }

    /** То же, что {@link #at}, но и запертая: только смотреть, класть и брать нельзя. */
    static Container look(Level world3, BlockPos p, RecipeType<?>... kinds) {
        if (p == null || !block(world3.getBlockState(p))) {
            return null;
        }

        BlockEntity entity = world3.getBlockEntity(p);
        RecipeType<? extends AbstractCookingRecipe> kind = kind(entity);
        if (kind == null) {
            return null;
        }

        for (RecipeType<?> wanted : kinds) {
            if (wanted == kind) {
                return (Container)entity;
            }
        }

        return null;
    }

    /** Чем жарит эта печка; null - не печка или жарит не как обычная печь (её Боря не трогает). */
    static RecipeType<? extends AbstractCookingRecipe> kind(Object furnace) {
        if (furnace instanceof BlastFurnaceBlockEntity) {
            return RecipeType.BLASTING;
        } else if (furnace instanceof SmokerBlockEntity) {
            return RecipeType.SMOKING;
        } else if (furnace instanceof FurnaceBlockEntity) {
            return RecipeType.SMELTING;
        } else if (furnace instanceof AbstractFurnaceBlockEntity) {
            return null;
        }

        IronFurnaces found = ironFurnaces();
        if (found == null || !(furnace instanceof BlockEntity entity)) {
            return null;
        }

        try {
            return found.plain(entity) ? RecipeType.SMELTING : null;
        } catch (RuntimeException | LinkageError error) {
            ironFurnaces = null;
            McFriend.LOGGER.warn("Iron Furnaces furnace could not be read, its furnaces are not used", error);
            return null;
        }
    }

    /** Сколько ещё тиков горит огонь, без топлива в слоте. */
    static int burning(Container furnace) {
        return saved(furnace).getInt("BurnTime");
    }

    /** Сколько тиков уже жарится вещь во входе. */
    static int cooking(Container furnace) {
        return saved(furnace).getInt("CookTime");
    }

    // NBT печки без метаданных; не блок-сущность или ещё без мира - пусто.
    private static CompoundTag saved(Object furnace) {
        return furnace instanceof BlockEntity entity && entity.getLevel() != null
            ? entity.saveWithoutMetadata(entity.getLevel().registryAccess()) : new CompoundTag();
    }

    /** Горит: по свойству блока LIT, а у блока без него (Iron Furnaces тоже с ним) - по огню печки. */
    static boolean lit(Level world3, BlockPos p, Container furnace) {
        return world3.getBlockState(p).getOptionalValue(AbstractFurnaceBlock.LIT).orElseGet(() -> burning(furnace) > 0);
    }

    /** Открыто окно печки: ванильной или Iron Furnaces. */
    static boolean menu(AbstractContainerMenu menu) {
        if (menu instanceof AbstractFurnaceMenu) {
            return true;
        }

        IronFurnaces found = ironFurnaces();
        return found != null && found.menu.isInstance(menu);
    }

    // Зовётся на каждый блок секции при поиске: сперва класс блока, выключатель - только у печи мода.
    private static boolean ironFurnaceBlock(Block block) {
        IronFurnaces found = loadedIronFurnaces();
        return found != null && found.block.isInstance(block) && FriendModules.option(ID, true);
    }

    private static IronFurnaces ironFurnaces() {
        IronFurnaces found = loadedIronFurnaces();
        return found != null && FriendModules.option(ID, true) ? found : null;
    }

    private static IronFurnaces loadedIronFurnaces() {
        if (!lookedUp) {
            lookedUp = true;
            if (Platform.get().isModLoaded(MOD)) {
                try {
                    ironFurnaces = new IronFurnaces();
                } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                    McFriend.LOGGER.warn("Iron Furnaces classes not found, its furnaces are not used", error);
                }
            }
        }

        return ironFurnaces;
    }

    private static boolean allZero(int[] values) {
        for (int value : values) {
            if (value != 0) {
                return false;
            }
        }

        return true;
    }

    // BlockIronFurnaceBase - блок, BlockIronFurnaceTileBase - блок-сущность (TileEntityInventory: WorldlyContainer),
    // BlockIronFurnaceContainerBase - её окно. Дополнения - в слотах 3-5 и в NBT "Augment" ([красное, зелёное, синее],
    // 0 - нет), настройки - в NBT "AutoIO" ([автоввод, автовывод]) и "Redstone" ([0] - режим, 0 - без сигнала).
    private static final class IronFurnaces {
        final Class<?> block;
        final Class<?> entity;
        final Class<?> menu;

        IronFurnaces() throws ReflectiveOperationException {
            block = Class.forName("ironfurnaces.blocks.furnaces.BlockIronFurnaceBase");
            entity = Class.forName("ironfurnaces.tileentity.furnaces.BlockIronFurnaceTileBase");
            menu = Class.forName("ironfurnaces.container.furnaces.BlockIronFurnaceContainerBase");
            if (!Block.class.isAssignableFrom(block) || !BlockEntity.class.isAssignableFrom(entity)
                || !Container.class.isAssignableFrom(entity) || !AbstractContainerMenu.class.isAssignableFrom(menu)) {
                throw new ClassNotFoundException("Iron Furnaces classes changed");
            }
        }

        boolean plain(BlockEntity furnace) {
            if (!entity.isInstance(furnace) || !(furnace instanceof Container slots) || slots.getContainerSize() <= BLUE_AUGMENT
                || !slots.getItem(RED_AUGMENT).isEmpty() || !slots.getItem(BLUE_AUGMENT).isEmpty()) {
                return false;
            }

            CompoundTag saved = saved(furnace);
            if (!saved.contains("Augment", Tag.TAG_INT_ARRAY) || !saved.contains("AutoIO", Tag.TAG_INT_ARRAY)
                || !saved.contains("Redstone", Tag.TAG_INT_ARRAY)) {
                return false;
            }

            int[] augments = saved.getIntArray("Augment");
            int[] redstone = saved.getIntArray("Redstone");
            return augments.length >= 3 && augments[0] == 0 && augments[2] == 0 && allZero(saved.getIntArray("AutoIO"))
                && redstone.length >= 1 && redstone[0] == 0;
        }
    }
}
