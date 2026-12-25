package net.donila.friend.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Станки заказа, кроме верстака и печи: камнерез, кузнечный стол (перековка в незерит) и плавильная печь. Все - только
 * те, что уже стоят у дома (в 32 блоках от его середины, 24 по высоте): своих Боря не ставит и не делает. Плавильная
 * печь идёт вместо обычной, если её рецепт из того же входа даёт то же самое (руда, сырой металл) - вдвое быстрее.
 * Операция камнереза и кузнечного стола - как у верстака ({@link CraftOrderTask#craftOnce}), целиком в одном тике:
 * рецепт по id, вход из мешка, проверка совпадения и места на копии мешка - и только потом списать вход и положить
 * выход.
 *
 * <p>По мотивам Velcheor137/borya_ai 85356ac {@code task/Stations}; исходный код DoNila.
 */
final class Stations {
    static final int FAR = 32;
    static final int FAR_UP = 24;

    private Stations() {
    }

    static Block block(CraftPlanner.Station station) {
        return switch (station) {
            case STONECUTTER -> Blocks.STONECUTTER;
            case SMITHING -> Blocks.SMITHING_TABLE;
            case FURNACE -> Blocks.FURNACE;
            case CRAFT -> Blocks.CRAFTING_TABLE;
        };
    }

    static boolean is(ServerLevel world3, BlockPos p, CraftPlanner.Station station) {
        return p != null && world3.isLoaded(p) && world3.getBlockState(p).is(block(station));
    }

    /** Ближний камнерез или кузнечный стол у места; null - нет. */
    static BlockPos nearest(ServerLevel world3, BlockPos where, CraftPlanner.Station station) {
        Block kind = block(station);
        return nearest(world3, where, state -> state.is(kind), p -> true);
    }

    /** Какие из станков, что сам не ставит, стоят у места: для планировщика. */
    static Set<CraftPlanner.Station> near(ServerLevel world3, BlockPos where) {
        Set<CraftPlanner.Station> found = EnumSet.noneOf(CraftPlanner.Station.class);
        for (CraftPlanner.Station station : List.of(CraftPlanner.Station.STONECUTTER, CraftPlanner.Station.SMITHING)) {
            if (nearest(world3, where, station) != null) {
                found.add(station);
            }
        }

        return found;
    }

    /** Плавильная печь из того же входа даёт то же, что обычная. */
    static boolean blasts(ServerLevel world3, Item input, Item output) {
        return world3.getRecipeManager()
            .getRecipeFor(RecipeType.BLASTING, new SingleRecipeInput(new ItemStack(input)), world3)
            .map(holder -> holder.value().getResultItem(world3.registryAccess()).is(output))
            .orElse(false);
    }

    /** Ближняя свободная плавильная печь у места; null - нет. */
    static BlockPos freeBlastFurnace(ServerLevel world3, BlockPos where) {
        return nearest(world3, where, AnyFurnace::block, p -> blast(world3, p) && freeOven(world3, p));
    }

    /** Печь заказа: обычная или плавильная, и модовая, что жарит как они ({@link AnyFurnace}). */
    static Container oven(ServerLevel world3, BlockPos p) {
        return AnyFurnace.at(world3, p, RecipeType.SMELTING, RecipeType.BLASTING);
    }

    /** Пустые вход и выход, без воронок рядом (как {@link Furnace#free}, и для плавильной печи). */
    static boolean freeOven(ServerLevel world3, BlockPos p) {
        Container furnace = oven(world3, p);
        if (furnace == null || !furnace.getItem(Furnace.ENTRANCE).isEmpty() || !furnace.getItem(Furnace.EXIT).isEmpty()) {
            return false;
        }

        for (Direction d : Direction.values()) {
            if (world3.getBlockState(p.relative(d)).is(Blocks.HOPPER)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Занятые печи заказа у места: во входе что-то плавится или в выходе лежит готовое. Такая печь освободится, когда
     * плавка кончится и готовое заберут (его дело с железом или игрок) - заказ её ждёт ({@link CraftOrderTask}, не
     * дольше FURNACE_WAITS раз), а не делает и не ставит свою. Раньше печь с одним готовым в выходе не была ни
     * свободной, ни занятой, и заказ планировал свою печку (добывал на неё камень).
     */
    static List<BlockPos> busyOvens(ServerLevel world3, BlockPos where) {
        return all(world3, where, AnyFurnace::block, p -> {
            Container furnace = oven(world3, p);
            return furnace != null && (!furnace.getItem(Furnace.ENTRANCE).isEmpty() || !furnace.getItem(Furnace.EXIT).isEmpty());
        });
    }

    /** Что выйдет из этих печей: выплавка того, что лежит у них во входе. */
    static Set<Item> coming(ServerLevel world3, List<BlockPos> ovens) {
        Set<Item> coming = new HashSet<>();
        for (BlockPos p : ovens) {
            Container furnace = oven(world3, p);
            Item cooked = furnace == null ? Items.AIR : cooked(world3, furnace.getItem(Furnace.ENTRANCE));
            if (cooked != Items.AIR) {
                coming.add(cooked);
            }
        }

        return coming;
    }

    /** Во что печь (обычная, потом плавильная) переплавит эту вещь; Items.AIR - ни во что. */
    static Item cooked(ServerLevel world3, ItemStack input) {
        if (input.isEmpty()) {
            return Items.AIR;
        }

        SingleRecipeInput probe = new SingleRecipeInput(input.copyWithCount(1));
        Item smelted = world3.getRecipeManager()
            .getRecipeFor(RecipeType.SMELTING, probe, world3)
            .map(holder -> holder.value().getResultItem(world3.registryAccess()).getItem())
            .orElse(Items.AIR);
        if (smelted != Items.AIR) {
            return smelted;
        }

        return world3.getRecipeManager()
            .getRecipeFor(RecipeType.BLASTING, probe, world3)
            .map(holder -> holder.value().getResultItem(world3.registryAccess()).getItem())
            .orElse(Items.AIR);
    }

    static boolean blast(ServerLevel world3, BlockPos p) {
        return p != null && world3.isLoaded(p) && AnyFurnace.at(world3, p, RecipeType.BLASTING) != null;
    }

    static SoundEvent sound(CraftPlanner.Station station) {
        return station == CraftPlanner.Station.SMITHING ? SoundEvents.SMITHING_TABLE_USE : SoundEvents.UI_STONECUTTER_TAKE_RESULT;
    }

    private static BlockPos nearest(ServerLevel world3, BlockPos where, Predicate<BlockState> kind, Predicate<BlockPos> fits) {
        List<BlockPos> found = all(world3, where, kind, fits);
        return found.isEmpty() ? null : found.get(0);
    }

    // Как Furnace.freeNearby: по загруженным кускам, только секции, где такой блок может быть; ближние первыми.
    private static List<BlockPos> all(ServerLevel world3, BlockPos where, Predicate<BlockState> kind, Predicate<BlockPos> fits) {
        List<BlockPos> found = new ArrayList<>();
        for (int cx = SectionPos.blockToSectionCoord(where.getX() - FAR); cx <= SectionPos.blockToSectionCoord(where.getX() + FAR); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(where.getZ() - FAR); cz <= SectionPos.blockToSectionCoord(where.getZ() + FAR); cz++) {
                LevelChunk chunk = world3.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }

                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    LevelChunkSection section = sections[i];
                    int low = SectionPos.sectionToBlockCoord(chunk.getMinSection() + i);
                    if (section == null || section.hasOnlyAir() || Math.abs(low + 8 - where.getY()) > FAR_UP || !section.maybeHas(kind)) {
                        continue;
                    }

                    for (int x = 0; x < 16; x++) {
                        for (int y = 0; y < 16; y++) {
                            for (int z = 0; z < 16; z++) {
                                if (kind.test(section.getBlockState(x, y, z))) {
                                    BlockPos p = new BlockPos(SectionPos.sectionToBlockCoord(cx) + x, low + y, SectionPos.sectionToBlockCoord(cz) + z);
                                    if (p.distSqr(where) <= FAR * FAR && fits.test(p)) {
                                        found.add(p);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        found.sort(Comparator.comparingDouble(p -> p.distSqr(where)));
        return found;
    }

    /**
     * Одна операция камнереза или кузнечного стола. Основа кузнечного стола берётся и неношеной (Damage:0), только из
     * общих клеток мешка: инструменты в его клетках - его снаряжение, их заказ не тратит.
     */
    static CraftOrderTask.Made once(BoryaEntity who, ServerLevel world3, CraftPlanner.Step step) {
        CraftPlanner.Way way = step.way();
        Optional<RecipeHolder<?>> found = world3.getRecipeManager().byKey(way.id());
        if (found.isEmpty() || !(found.get().value() instanceof StonecutterRecipe || found.get().value() instanceof SmithingTransformRecipe)) {
            return CraftOrderTask.Made.CHANGED;
        }

        Container bag = who.bag();
        ItemStack[] parts = new ItemStack[way.slots().size()];
        Map<Integer, Integer> used = new HashMap<>();
        for (int k = 0; k < way.slots().size(); k++) {
            boolean base = way.station() == CraftPlanner.Station.SMITHING && k == 1;
            int slot = base ? baseSlot(bag, step.inputs().get(k), used) : CraftOrderTask.slotWith(bag, step.inputs().get(k), used);
            if (slot < 0) {
                return CraftOrderTask.Made.NO_INPUT;
            }

            used.merge(slot, 1, Integer::sum);
            parts[k] = bag.getItem(slot).copyWithCount(1);
        }

        List<ItemStack> results;
        if (found.get().value() instanceof SmithingTransformRecipe smithing) {
            if (parts.length != 3) {
                return CraftOrderTask.Made.CHANGED;
            }

            results = results(smithing, new SmithingRecipeInput(parts[0], parts[1], parts[2]), world3);
        } else {
            if (parts.length != 1) {
                return CraftOrderTask.Made.CHANGED;
            }

            results = results((StonecutterRecipe)found.get().value(), new SingleRecipeInput(parts[0]), world3);
        }

        if (results == null || !results.get(0).is(way.output())) {
            return CraftOrderTask.Made.CHANGED;
        }

        ItemStack output = results.get(0);
        if (!CraftOrderTask.roomAfter(bag, used, results)) {
            return CraftOrderTask.Made.NO_ROOM;
        }

        for (Map.Entry<Integer, Integer> spent : used.entrySet()) {
            ItemStack stack = bag.getItem(spent.getKey());
            stack.shrink(spent.getValue());
            if (stack.isEmpty()) {
                bag.setItem(spent.getKey(), ItemStack.EMPTY);
            }
        }

        bag.setChanged();
        for (ItemStack result : results) {
            ItemStack remainder = CraftOrderTask.intoBag(bag, result);
            if (!remainder.isEmpty()) {
                // Не должно случиться: место проверено на копии мешка.
                Toss.underFeet(who, remainder, who.position());
            }
        }

        McFriend.LOGGER.debug("Боря: заказ — {}: сделал {} × {}", way.station(), output.getCount(), output.getItem());
        return CraftOrderTask.Made.DONE;
    }

    // Выход и остатки рецепта для этого входа (выход - первым); null - вход не подходит или выхода нет.
    private static <I extends RecipeInput> List<ItemStack> results(Recipe<I> recipe, I input, ServerLevel world3) {
        if (!recipe.matches(input, world3)) {
            return null;
        }

        ItemStack output = recipe.assemble(input, world3.registryAccess());
        if (output.isEmpty()) {
            return null;
        }

        List<ItemStack> results = new ArrayList<>();
        results.add(output);
        for (ItemStack rest : recipe.getRemainingItems(input)) {
            if (!rest.isEmpty()) {
                results.add(rest);
            }
        }

        return results;
    }

    // Только общие клетки мешка: клетки инструментов - его снаряжение, не материал.
    private static int baseSlot(Container bag, Item item, Map<Integer, Integer> used) {
        for (int i = 0; i < Math.min(BoryaSack.USUALLY2, bag.getContainerSize()); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(item) && CraftStock.unworn(stack) && stack.getCount() > used.getOrDefault(i, 0)) {
                return i;
            }
        }

        return -1;
    }
}
