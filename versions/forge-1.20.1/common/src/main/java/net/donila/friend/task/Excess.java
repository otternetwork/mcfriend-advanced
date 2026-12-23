package net.donila.friend.task;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import net.donila.friend.box.Box;
import net.donila.friend.box.SlotStore;
import net.donila.friend.box.Storage;
import net.donila.friend.drop.ItemsInside;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.food.Food;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

public final class Excess {
    public static final int ROW = 9;
    static final double FOOD_ONESELF = 10.0;
    static final int SIMPLE = 0;
    static final int WITH_BEAST = 1;
    static final int STOCK = 2;
    static final int OTHER_STUFF = 3;
    static final int NEVER = -1;

    private Excess() {
    }

    public static int[] own(BoryaEntity who) {
        Container sack = who.bag();
        int[] own = new int[27];
        List<Integer> food = new ArrayList<>();

        for (int i = 0; i < 27; i++) {
            ItemStack s = sack.getItem(i);
            if (!s.isEmpty()) {
                if (yourOrNeed(who, s)) {
                    own[i] = s.getCount();
                } else if (Eat.maySelf(s)) {
                    food.add(i);
                }
            }
        }

        food.sort((a, b) -> Double.compare(Food.restores(sack.getItem(a)), Food.restores(sack.getItem(b))));
        double gathered = 0.0;

        for (int i : food) {
            if (gathered >= 10.0) {
                break;
            }

            ItemStack s = sack.getItem(i);
            double give = Math.max(0.1, Food.restores(s));
            int must = Math.min(s.getCount(), (int)Math.ceil((10.0 - gathered) / give));
            own[i] = must;
            gathered += must * give;
        }

        return own;
    }

    static boolean yourOrNeed(BoryaEntity who, ItemStack s) {
        if (s.is(ItemTags.BEDS) || Ranged.crossbow(s)) {
            // У арбалета, в отличие от лука, нет своей ячейки мешка: с навыком «Арбалет» он не лишний и в сундук не уходит.
            return true;
        } else if (net.donila.friend.skills.BoryaSkills.fishing() && Fishing.rod(s)) {
            // С навыком «Рыбалка» удочка нужна ему самому: в сундук не уходит.
            return true;
        } else if (who.firewood() != null && WoodenThings.log(s)) {
            return true;
        } else {
            return !WoodenThings.mines2() || !WoodenThings.ownTree(s) && !IronThings.own(who, s)
                ? who.underGround().existsYour() && Underground.ore2(s)
                : true;
        }
    }

    public static int place(BoryaEntity who) {
        int[] own = own(who);
        int n = 0;

        for (int i = 0; i < 27; i++) {
            if (who.bag().getItem(i).getCount() > own[i]) {
                n++;
            }
        }

        return n;
    }

    public static boolean packed(BoryaEntity who) {
        for (int i = 0; i < net.donila.friend.skills.BoryaSkills.bagSlots(); i++) {
            if (who.bag().getItem(i).isEmpty()) {
                return false;
            }
        }

        return true;
    }

    // -1 - не выбрасывать вовсе: еда, ценное, кровать и вещь с вещами внутри (рюкзак, шалкер) - они только в сундук.
    static int tier(ItemStack s) {
        if (s.getItem().getFoodProperties() != null || Valuables.mark(s) != null || s.is(ItemTags.BEDS)
            || ItemsInside.holds(s)) {
            return -1;
        } else if (s.is(Items.GRAVEL)
            || s.is(Items.SAND)
            || s.is(Items.RED_SAND)
            || s.is(Items.FLINT)
            || net.donila.friend.wood.Trees.saplingItem(s)
            || s.is(Items.STICK)
            || s.is(ItemTags.VILLAGER_PLANTABLE_SEEDS)
            || s.is(Items.WHEAT_SEEDS)
            || BoryaSack.block(s)
            || s.is(Items.COBBLED_DEEPSLATE)
            || s.is(Items.ANDESITE)
            || s.is(Items.DIORITE)
            || s.is(Items.GRANITE)
            || s.is(Items.TUFF)
            || s.is(Items.NETHERRACK)
            || s.is(Items.DEAD_BUSH)
            || s.is(Items.GRASS)
            || s.is(Items.FERN)
            || s.is(Items.CLAY_BALL)
            || s.is(Items.STONE)) {
            return 0;
        } else if (s.is(Items.LEATHER) || s.is(Items.FEATHER) || s.is(ItemTags.WOOL)) {
            return 1;
        } else {
            return !(s.getItem() instanceof ArmorItem) && BoryaSack.own2(s) < 0 && !ToolKind.shovel(s) ? 3 : 2;
        }
    }

    public static ItemStack tossed(BoryaEntity who) {
        Container sack = who.bag();
        int[] own = own(who);
        int best = -1;
        int tierBest = Integer.MAX_VALUE;

        for (int i = 0; i < 27; i++) {
            ItemStack s = sack.getItem(i);
            if (!s.isEmpty() && own[i] <= 0 && !who.tasks().reservesCarcass(s)) {
                int with = tier(s);
                if (with != -1 && (with < tierBest || with == tierBest && s.getCount() < sack.getItem(best).getCount())) {
                    best = i;
                    tierBest = with;
                }
            }
        }

        if (best < 0) {
            return ItemStack.EMPTY;
        }

        ItemStack what = sack.getItem(best).copy();
        sack.setItem(best, ItemStack.EMPTY);
        sack.setChanged();
        Vec3 gaze = who.getLookAngle();
        Vec3 aside = new Vec3(-gaze.z, 0.0, gaze.x);
        Vec3 whereTo = aside.lengthSqr() < 1.0E-4 ? who.position().add(1.3, 0.0, 0.0) : who.position().add(aside.normalize().scale(1.3));
        Toss.underFeet(who, what, whereTo);
        return what;
    }

    public static BlockPos chest(BoryaEntity who, ServerLevel world3, double far) {
        return chest(who, world3, far, pos -> true);
    }

    static BlockPos chest(BoryaEntity who, ServerLevel world3, double far, java.util.function.Predicate<BlockPos> candidate) {
        HomeMemory.Home home = who.home().home();
        if (home != null && !(Math.hypot(who.getX() - home.x(), who.getZ() - home.z()) > far + 24.0)) {
            List<ItemStack> excess = excess(who);
            if (excess.isEmpty()) {
                return null;
            }

            int cx = Mth.floor(home.x());
            int cz = Mth.floor(home.z());
            BlockPos best2 = null;
            double nearest = far * far;

            for (BlockPos p : BlockPos.betweenClosed(cx - 24, home.lower() - 1, cz - 24, cx + 24, home.top() + 1, cz + 24)) {
                if (!candidate.test(p)) continue;
                // Ловушки отсекает сам Storage (storage() ниже); Box.trapped здесь отсёк бы и ящики Storage Drawers:
                // с улучшением «редстоун» они всегда источник сигнала.
                if (!world3.isLoaded(p) || !BoryaBed.inHome(home, p)) continue;
                boolean meatStock = Butchercraft.meatStock(world3, p);
                if (storage(who, world3, p, meatStock)) {
                    double d = who.distanceToSqr(Vec3.atCenterOf(p));
                    if (!(d > nearest)) {
                        Container boxN = Box.at(world3, p);
                        SlotStore store = boxN == null ? Storage.handler(world3, p) : null;
                        if (boxN != null
                            ? placeExists(boxN, excess, meatStock)
                            : store != null && placeExists(store, excess)) {
                            best2 = p.immutable();
                            nearest = d;
                        }
                    }
                }
            }

            return best2;
        } else {
            return null;
        }
    }

    static List<ItemStack> excess(BoryaEntity who) {
        Container sack = who.bag();
        int[] own = own(who);
        List<ItemStack> all = new ArrayList<>();

        boolean overflow = ((BoryaSack) who.bag()).hasOverflow();
        int slots = net.donila.friend.skills.BoryaSkills.bagSlots();
        for (int i = overflow ? slots : 0; i < (overflow ? 27 : slots); i++) {
            ItemStack s = sack.getItem(i);
            if (s.getCount() > (overflow ? 0 : own[i]) && !who.tasks().reservesCarcass(s)) {
                all.add(s.copyWithCount(s.getCount() - (overflow ? 0 : own[i])));
            }
        }

        return all;
    }

    static boolean placeExists(Container boxN, List<ItemStack> what, boolean meatStock) {
        for (int i = 0; i < boxN.getContainerSize(); i++) {
            ItemStack there2 = boxN.getItem(i);

            for (ItemStack s : what) {
                if (!accepts(s, meatStock)) continue;
                if (there2.isEmpty()
                    ? boxN.canPlaceItem(i, s)
                    : ItemStack.isSameItemSameTags(there2, s) && there2.getCount() < there2.getMaxStackSize() && boxN.canPlaceItem(i, s)) {
                    return true;
                }
            }
        }

        return false;
    }

    // Хранилище мода - не мясной склад (тот - сундук с именем), и кладётся только то, что SlotStore примет.
    static boolean placeExists(SlotStore store, List<ItemStack> what) {
        for (ItemStack s : what) {
            if (accepts(s, false) && store.room(s) > 0) {
                return true;
            }
        }

        return false;
    }

    private static boolean accepts(ItemStack stack, boolean meatStock) {
        return !Butchercraft.option("meatStock") || meatStock == Butchercraft.meat(stack);
    }

    static boolean hasMeatToStore(BoryaEntity who) {
        return Butchercraft.option("meatStock") && excess(who).stream().anyMatch(Butchercraft::meat);
    }

    public static int placed2(BoryaEntity who, Container boxN) {
        return placed2(who, boxN, false);
    }

    static int placed2(BoryaEntity who, Container boxN, boolean meatStock) {
        int placed = placed2(who, meatStock, parts2 -> inBoxN(boxN, parts2));
        boxN.setChanged();
        return placed;
    }

    // В хранилище мода: каждая часть - через SlotStore.put, что не легло, остаётся в мешке.
    static int placed2(BoryaEntity who, SlotStore store) {
        return placed2(who, false, store::put);
    }

    // Лишнее из мешка в хранилище: into кладёт часть и возвращает то, что не легло.
    private static int placed2(BoryaEntity who, boolean meatStock, UnaryOperator<ItemStack> into) {
        Container sack = who.bag();
        int[] own = own(who);
        int placed = 0;

        boolean overflow = ((BoryaSack) who.bag()).hasOverflow();
        int slots = net.donila.friend.skills.BoryaSkills.bagSlots();
        for (int i = overflow ? slots : 0; i < (overflow ? 27 : slots); i++) {
            ItemStack s = sack.getItem(i);
            int excess = s.getCount() - (overflow ? 0 : own[i]);
            if (excess > 0 && !who.tasks().reservesCarcass(s) && accepts(s, meatStock)) {
                ItemStack parts2 = s.copyWithCount(excess);
                int lay = excess - into.apply(parts2).getCount();
                if (lay > 0) {
                    s.shrink(lay);
                    placed += lay;
                    if (s.isEmpty()) {
                        sack.setItem(i, ItemStack.EMPTY);
                    }
                }
            }
        }

        sack.setChanged();
        return placed;
    }

    static ItemStack inBoxN(Container boxN, ItemStack s) {
        for (int i = 0; i < boxN.getContainerSize() && !s.isEmpty(); i++) {
            ItemStack there2 = boxN.getItem(i);
            // Предел стопки - и предмета, и самого хранилища: у модового он может быть меньше 64.
            int most = Math.min(there2.getMaxStackSize(), boxN.getMaxStackSize());
            if (!there2.isEmpty() && ItemStack.isSameItemSameTags(there2, s) && there2.getCount() < most && boxN.canPlaceItem(i, s)) {
                int n = Math.min(most - there2.getCount(), s.getCount());
                there2.grow(n);
                s.shrink(n);
            }
        }

        for (int i = 0; i < boxN.getContainerSize() && !s.isEmpty(); i++) {
            if (boxN.getItem(i).isEmpty() && boxN.canPlaceItem(i, s)) {
                int n = Math.min(s.getCount(), Math.min(s.getMaxStackSize(), boxN.getMaxStackSize()));
                boxN.setItem(i, s.copyWithCount(n));
                s.shrink(n);
            }
        }

        return s;
    }

    // Куда можно разгрузиться: хранилище (Storage: сундук, железный сундук, ящик мода...), мясной склад Butchercraft
    // или бочка, но бочка - только когда мешок не переполнен. chest() выбирает, а whole() проверяет выбранное по этому
    // одному правилу: раньше whole() бочку не пускал, «идёт разгрузиться» кончалось сразу и бралось снова, а Боря с
    // полным мешком не брал еду.
    static boolean storage(BoryaEntity who, ServerLevel world3, BlockPos p, boolean meatStock) {
        Storage.Kind kind = Storage.kind(world3, p);
        return meatStock
            || kind == Storage.Kind.CHEST
            || kind == Storage.Kind.CONTAINER
            || kind == Storage.Kind.HANDLER
            || !who.hasBagOverflow() && kind == Storage.Kind.BARREL;
    }

    static boolean whole(BoryaEntity who, ServerLevel world3, BlockPos p) {
        return p != null && world3.isLoaded(p) && storage(who, world3, p, Butchercraft.meatStock(world3, p));
    }

    static boolean needDoes(BoryaEntity who, ItemEntity e) {
        ItemStack s = e.getItem();
        return s.getItem().getFoodProperties() != null || WoodenThings.log(s) || Underground.ore2(s) || e.getOwner() == who;
    }
}
