package net.donila.friend.food;

import net.donila.friend.McFriend;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BowlFoodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SuspiciousStewItem;

public final class Food {
    public static final double SCALE = 2.0;
    // Не еда для Бори, хоть и съедобно (mcfriend:never_eat; датапак дополнит): вино Let's Do Vinery не насыщает, а
    // действует - телепорт, невидимость, свечение, дурное знамение; в 1.21.1 его действия не видны в свойствах еды.
    // Он его не ест и не таскает у игрока, едой в запасах не считает; в сундук относит как ценное.
    private static final TagKey<Item> NEVER_EAT = TagKey.create(Registries.ITEM, McFriend.id("never_eat"));

    private Food() {
    }

    public static boolean edible(ItemStack stack) {
        return !stack.isEmpty() && !brew(stack) && !stack.is(NEVER_EAT) && stack.getItem().getFoodProperties() != null;
    }

    public static boolean brew(ItemStack stack) {
        return stack.is(Items.POTION)
            || stack.is(Items.SPLASH_POTION)
            || stack.is(Items.LINGERING_POTION);
    }

    public static double restores(ItemStack stack) {
        FoodProperties food = stack.getItem().getFoodProperties();
        return food == null ? 0.0 : food.getNutrition() / 2.0;
    }

    public static ItemStack best(Container bag, double room) {
        ItemStack best = ItemStack.EMPTY;
        double most = 0.0;
        if (bag != null && !(room <= 0.0)) {
            for (int slot = 0; slot < bag.getContainerSize(); slot++) {
                ItemStack stack = bag.getItem(slot);
                if (edible(stack)) {
                    double gives = restores(stack);
                    if (gives <= room && gives > most) {
                        most = gives;
                        best = stack;
                    }
                }
            }

            return best;
        } else {
            return best;
        }
    }

    public static ItemStack modest(Container bag, double room) {
        ItemStack best = ItemStack.EMPTY;
        double least = Double.MAX_VALUE;
        if (bag != null && !(room <= 0.0)) {
            for (int slot = 0; slot < bag.getContainerSize(); slot++) {
                ItemStack stack = bag.getItem(slot);
                if (edible(stack)) {
                    double gives = restores(stack);
                    if (gives <= room && gives < least) {
                        least = gives;
                        best = stack;
                    }
                }
            }

            return best;
        } else {
            return best;
        }
    }

    public static ItemStack smallest(Container bag) {
        ItemStack best = ItemStack.EMPTY;
        double least = Double.MAX_VALUE;
        if (bag == null) {
            return best;
        }

        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            ItemStack stack = bag.getItem(slot);
            if (edible(stack)) {
                double gives = restores(stack);
                if (gives < least) {
                    least = gives;
                    best = stack;
                }
            }
        }

        return best;
    }

    public static int chewTicks(ItemStack stack) {
        FoodProperties food = stack.getItem().getFoodProperties();
        return food == null ? 0 : Math.max(1, Math.round((food.isFastFood() ? 0.8F : 1.6F) * 20.0F));
    }

    /** Посуда, что остаётся от съеденной порции: остаток предмета в рецептах, а у ванильных похлёбок - миска. */
    public static ItemStack leftover(ItemStack portion) {
        Item rest = portion.getItem().getCraftingRemainingItem();
        if (rest != null) {
            return new ItemStack(rest);
        }

        // Ванильные похлёбки остатка в рецептах не называют: миску отдаёт сам предмет, когда его доели.
        boolean stew = portion.getItem() instanceof BowlFoodItem || portion.getItem() instanceof SuspiciousStewItem;
        return stew ? new ItemStack(Items.BOWL) : ItemStack.EMPTY;
    }

    public static double eat(Container bag, ItemStack stack) {
        if (bag != null && edible(stack)) {
            double gives = restores(stack);
            stack.shrink(1);

            for (int slot = 0; slot < bag.getContainerSize(); slot++) {
                if (bag.getItem(slot) == stack && stack.isEmpty()) {
                    bag.setItem(slot, ItemStack.EMPTY);
                    break;
                }
            }

            bag.setChanged();
            return gives;
        } else {
            return 0.0;
        }
    }
}
