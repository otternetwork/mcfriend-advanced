package net.donila.friend.task;

import java.util.function.Predicate;
import net.donila.friend.box.Box;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

/**
 * Печка или коптильня для чего угодно, что Боря жарит не ради железа: найти свободную, положить своё и топливо из
 * мешка, забрать своё готовое или вернуть недожаренное. Только настоящие предметы в настоящей печке; перед каждым
 * перекладыванием печка проверяется заново, а у печки, которой пользуется игрок (открыто её окно рядом), Боря ничего
 * не трогает. Сколько он положил, помнит само дело (Cooking): забирать отсюда можно не больше своего.
 *
 * <p>В отличие от {@link Smeltery}/{@link Furnace}, тут нет учёта железа (IronStock), долгов и своей печки: любая
 * свободная печь (FURNACE) или коптильня (SMOKER) у дома, рецепт - по типу печки из RecipeManager, топливо - уголь,
 * потом доски (брёвна в мешке пилит на доски). Слоты печки те же: 0 - сырьё, 1 - топливо, 2 - готовое.
 */
final class FurnaceWork {
    static final int ENTRANCE = 0;
    static final int FUEL = 1;
    static final int EXIT = 2;
    /** Тиков горения печки на одну вещь. Коптильня жарит вдвое быстрее, но и топливо жжёт вдвое быстрее. */
    static final int PER_ITEM = 200;
    /** Ближе этого игрок с открытым окном печки - печкой пользуются. */
    static final double PLAYER_AT_IT = 8.0;

    private FurnaceWork() {
    }

    static boolean cooker(BlockState s) {
        return s.is(Blocks.FURNACE) || s.is(Blocks.SMOKER);
    }

    static AbstractFurnaceBlockEntity at(ServerLevel world3, BlockPos p) {
        if (p != null && world3.isLoaded(p) && cooker(world3.getBlockState(p))) {
            return world3.getBlockEntity(p) instanceof AbstractFurnaceBlockEntity furnace2 ? furnace2 : null;
        } else {
            return null;
        }
    }

    // Чьё окно открыто, у меню печки не спросить (контейнер у него закрытый), поэтому - любой игрок рядом с открытым
    // окном печки или коптильни.
    static boolean playerAtIt(ServerLevel world3, BlockPos p) {
        Vec3 center = Vec3.atCenterOf(p);

        for (ServerPlayer player : world3.players()) {
            if (!player.isSpectator()
                && player.containerMenu instanceof AbstractFurnaceMenu
                && player.distanceToSqr(center) <= PLAYER_AT_IT * PLAYER_AT_IT) {
                return true;
            }
        }

        return false;
    }

    /** Свободна: сырья и готового нет, воронок рядом нет, никто ею сейчас не пользуется. Топливо в ней может быть. */
    static boolean free(ServerLevel world3, BlockPos p) {
        AbstractFurnaceBlockEntity furnace2 = at(world3, p);
        if (furnace2 == null || !furnace2.getItem(ENTRANCE).isEmpty() || !furnace2.getItem(EXIT).isEmpty()) {
            return false;
        }

        for (Direction d : Direction.values()) {
            if (world3.getBlockState(p.relative(d)).is(Blocks.HOPPER)) {
                return false;
            }
        }

        return !playerAtIt(world3, p);
    }

    /** Ближайшая к center свободная печь или коптильня не дальше far по горизонтали (и 24 по высоте). */
    static BlockPos freeNear(ServerLevel world3, BlockPos center, int far) {
        BlockPos best = null;
        double nearest = (double)far * far;
        Predicate<BlockState> cooker = FurnaceWork::cooker;

        for (int kx = SectionPos.blockToSectionCoord(center.getX() - far); kx <= SectionPos.blockToSectionCoord(center.getX() + far); kx++) {
            for (int kz = SectionPos.blockToSectionCoord(center.getZ() - far); kz <= SectionPos.blockToSectionCoord(center.getZ() + far); kz++) {
                LevelChunk chunk = world3.getChunkSource().getChunkNow(kx, kz);
                if (chunk == null) {
                    continue;
                }

                LevelChunkSection[] sections = chunk.getSections();
                for (int ch = 0; ch < sections.length; ch++) {
                    LevelChunkSection section = sections[ch];
                    int lowerY = SectionPos.sectionToBlockCoord(chunk.getMinSection() + ch);
                    if (section == null || section.hasOnlyAir() || Math.abs(lowerY + 8 - center.getY()) > 24 || !section.maybeHas(cooker)) {
                        continue;
                    }

                    for (int x = 0; x < 16; x++) {
                        for (int y = 0; y < 16; y++) {
                            for (int z = 0; z < 16; z++) {
                                if (cooker(section.getBlockState(x, y, z))) {
                                    BlockPos p = new BlockPos(SectionPos.sectionToBlockCoord(kx) + x, lowerY + y, SectionPos.sectionToBlockCoord(kz) + z);
                                    double dx = p.getX() - center.getX();
                                    double dz = p.getZ() - center.getZ();
                                    double d = dx * dx + dz * dz;
                                    if (d <= nearest && Math.abs(p.getY() - center.getY()) <= 24 && free(world3, p)) {
                                        nearest = d;
                                        best = p;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return best;
    }

    private static RecipeType<? extends AbstractCookingRecipe> recipeType(AbstractFurnaceBlockEntity furnace2) {
        return furnace2 instanceof SmokerBlockEntity ? RecipeType.SMOKING : RecipeType.SMELTING;
    }

    /** Что из raw выйдет в этой печке; пусто - эта печка его не жарит. */
    static ItemStack result(ServerLevel world3, AbstractFurnaceBlockEntity furnace2, ItemStack raw) {
        if (raw.isEmpty()) {
            return ItemStack.EMPTY;
        }

        SingleRecipeInput entrance = new SingleRecipeInput(raw.copyWithCount(1));
        return world3.getRecipeManager()
            .getRecipeFor(recipeType(furnace2), entrance, world3)
            .map(recipe -> recipe.value().getResultItem(world3.registryAccess()).copy())
            .orElse(ItemStack.EMPTY);
    }

    static boolean fuel(ItemStack s) {
        return IronThings.coal(s) || WoodenThings.plank(s) || WoodenThings.log(s);
    }

    static boolean fuelInBag(BoryaEntity who) {
        return Box.has(who.bag(), FurnaceWork::fuel);
    }

    /** Сколько ещё прогорит, в тиках обычной печки: остаток огня и топливо в слоте. */
    static int fire(AbstractFurnaceBlockEntity furnace2) {
        int burns = furnace2.getLevel() == null ? 0 : furnace2.saveWithoutMetadata(furnace2.getLevel().registryAccess()).getShort("BurnTime");
        if (furnace2 instanceof SmokerBlockEntity) {
            burns *= 2;
        }

        ItemStack firebox = furnace2.getItem(FUEL);
        return burns + firebox.getCount() * AbstractFurnaceBlockEntity.getFuel().getOrDefault(firebox.getItem(), 0);
    }

    /**
     * Подложить топлива из мешка, чтобы хватило на items вещей: сперва уголь, потом доски (брёвна пилит на доски).
     * Чужое топливо в слоте не вынимает: добавляет только такое же. Хватило ли теперь огня.
     */
    static boolean heat(BoryaEntity who, ServerLevel world3, AbstractFurnaceBlockEntity furnace2, int items) {
        int must = items * PER_ITEM - fire(furnace2);
        if (must <= 0) {
            return true;
        }

        ItemStack firebox = furnace2.getItem(FUEL);
        if (firebox.isEmpty() || IronThings.coal(firebox)) {
            Item coal = firebox.isEmpty() ? firstOf(who.bag(), IronThings::coal) : firebox.getItem();
            if (coal != null) {
                int burns = AbstractFurnaceBlockEntity.getFuel().getOrDefault(coal, 1600);
                must -= addFuel(who, furnace2, coal, (must + burns - 1) / burns) * burns;
            }
        }

        firebox = furnace2.getItem(FUEL);
        if (must > 0 && (firebox.isEmpty() || WoodenThings.plank(firebox))) {
            int plank2 = (must + 300 - 1) / 300;
            WoodenThings.inPlank(who, world3, plank2);
            Item plank = firebox.isEmpty() ? firstOf(who.bag(), WoodenThings::plank) : firebox.getItem();
            if (plank != null) {
                int burns = AbstractFurnaceBlockEntity.getFuel().getOrDefault(plank, 300);
                must -= addFuel(who, furnace2, plank, (must + burns - 1) / burns) * burns;
            }
        }

        return must <= 0;
    }

    private static Item firstOf(Container bag, Predicate<ItemStack> what) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack s = bag.getItem(i);
            if (!s.isEmpty() && what.test(s) && s.getComponentsPatch().isEmpty()) {
                return s.getItem();
            }
        }

        return null;
    }

    private static int addFuel(BoryaEntity who, AbstractFurnaceBlockEntity furnace2, Item what, int howMany) {
        ItemStack firebox = furnace2.getItem(FUEL);
        if (!firebox.isEmpty() && (!firebox.is(what) || !firebox.getComponentsPatch().isEmpty())) {
            return 0;
        }

        int room = firebox.isEmpty() ? new ItemStack(what).getMaxStackSize() : firebox.getMaxStackSize() - firebox.getCount();
        ItemStack take = Toss.take(who.bag(), new ItemStack(what), Math.min(howMany, room));
        if (take.isEmpty()) {
            return 0;
        }

        if (firebox.isEmpty()) {
            furnace2.setItem(FUEL, take);
        } else {
            firebox.grow(take.getCount());
            furnace2.setChanged();
        }

        return take.getCount();
    }

    /** Положить до howMany своих kind из мешка в сырьё: только в пустой слот или к таким же. Сколько легло. */
    static int putIn(BoryaEntity who, AbstractFurnaceBlockEntity furnace2, Item kind, int howMany) {
        ItemStack entrance = furnace2.getItem(ENTRANCE);
        if (!entrance.isEmpty() && (!entrance.is(kind) || !entrance.getComponentsPatch().isEmpty())) {
            return 0;
        }

        int room = entrance.isEmpty() ? new ItemStack(kind).getMaxStackSize() : entrance.getMaxStackSize() - entrance.getCount();
        ItemStack take = Toss.take(who.bag(), new ItemStack(kind), Math.min(howMany, room));
        if (take.isEmpty()) {
            return 0;
        }

        if (entrance.isEmpty()) {
            furnace2.setItem(ENTRANCE, take);
        } else {
            entrance.grow(take.getCount());
            furnace2.setChanged();
        }

        return take.getCount();
    }

    /** Забрать из готового до howMany вещей kind (только их, сколько влезет в мешок). Сколько взял. */
    static int takeOut(BoryaEntity who, AbstractFurnaceBlockEntity furnace2, Item kind, int howMany) {
        return takeFrom(who, furnace2, EXIT, kind, howMany);
    }

    /** Вернуть из сырья в мешок до howMany своих kind, которые ещё не прожарились. Сколько взял. */
    static int takeBack(BoryaEntity who, AbstractFurnaceBlockEntity furnace2, Item kind, int howMany) {
        return takeFrom(who, furnace2, ENTRANCE, kind, howMany);
    }

    private static int takeFrom(BoryaEntity who, AbstractFurnaceBlockEntity furnace2, int slot, Item kind, int howMany) {
        ItemStack there = furnace2.getItem(slot);
        if (howMany <= 0 || there.isEmpty() || !there.is(kind)) {
            return 0;
        }

        int fits = BagRoom.of(who.bag(), there.copyWithCount(Math.min(howMany, there.getCount())));
        if (fits <= 0) {
            return 0;
        }

        ItemStack remainder = who.stow(there.split(fits));
        if (!remainder.isEmpty()) {
            there.grow(remainder.getCount());
        }

        furnace2.setItem(slot, there.isEmpty() ? ItemStack.EMPTY : there);
        return fits - remainder.getCount();
    }
}
