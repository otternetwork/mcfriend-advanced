package net.donila.friend.task;

import java.util.Map;
import net.donila.friend.McFriend;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;

/**
 * Плавка любой вещи в настоящей печке, общая для заказов и других дел (готовка сырой еды и т. п.): найти свободную
 * печку, положить вход из мешка, докинуть топлива из мешка на нужное число вещей, потом забрать только то, что
 * вышло из этого входа. Ходить к печке и ждать - дело того, кто зовёт. Печка, что плавит как ванильная
 * ({@link Furnace#there}, {@link AnyFurnace}), без воронок рядом ({@link Furnace#free}).
 */
public final class Smelting {
    public static final int BATCH = 64;

    private Smelting() {
    }

    /** Ближняя свободная печка в 32 блоках от места (пустые вход и выход, без воронок). */
    public static BlockPos freeFurnace(ServerLevel world3, BlockPos near) {
        return Furnace.freeNearby(world3, near, null);
    }

    public static Container at(ServerLevel world3, BlockPos where) {
        return Furnace.there(world3, where);
    }

    /** Положить в печку до howMany штук input из мешка. Вход печки должен быть пуст или с тем же. Сколько положил. */
    public static int load(BoryaEntity who, Container furnace, Item input, int howMany) {
        ItemStack entrance = furnace.getItem(Furnace.ENTRANCE);
        if (!entrance.isEmpty() && (!entrance.is(input) || !entrance.getComponentsPatch().isEmpty())
            || !furnace.canPlaceItem(Furnace.ENTRANCE, new ItemStack(input))) {
            return 0;
        }

        int room = entrance.isEmpty() ? new ItemStack(input).getMaxStackSize() : entrance.getMaxStackSize() - entrance.getCount();
        ItemStack take = Toss.take(who.bag(), new ItemStack(input), Math.min(howMany, room));
        if (take.isEmpty()) {
            return 0;
        }

        if (entrance.isEmpty()) {
            furnace.setItem(Furnace.ENTRANCE, take);
        } else {
            entrance.grow(take.getCount());
            furnace.setChanged();
        }

        return take.getCount();
    }

    /**
     * Докинуть топлива из мешка, чтобы печка проработала ticks тиков: уголь (и древесный), потом доски, потом брёвна.
     * Ложь - топлива в мешке не хватило (что было, уже в печке).
     */
    public static boolean fuel(BoryaEntity who, ServerLevel world3, Container furnace, int ticks) {
        int must = ticks - Furnace.fire(world3, furnace);
        Map<Item, Integer> burns = AbstractFurnaceBlockEntity.getFuel();
        for (int pass = 0; pass < 3 && must > 0; pass++) {
            ItemStack firebox = furnace.getItem(Furnace.FUEL);
            Item fuel = firebox.isEmpty() ? bestFuel(who.bag(), pass) : (fits(firebox, pass) ? firebox.getItem() : null);
            int burn = fuel == null ? 0 : burns.getOrDefault(fuel, 0);
            if (burn <= 0 || !furnace.canPlaceItem(Furnace.FUEL, new ItemStack(fuel))) {
                continue;
            }

            int room = firebox.isEmpty() ? new ItemStack(fuel).getMaxStackSize() : firebox.getMaxStackSize() - firebox.getCount();
            ItemStack take = Toss.take(who.bag(), new ItemStack(fuel), Math.min(room, (must + burn - 1) / burn));
            if (take.isEmpty()) {
                continue;
            }

            if (firebox.isEmpty()) {
                furnace.setItem(Furnace.FUEL, take);
            } else {
                firebox.grow(take.getCount());
                furnace.setChanged();
            }

            must -= take.getCount() * burn;
            McFriend.LOGGER.info("Боря: печка — положил топливо: {} × {}", take.getCount(), fuel);
        }

        return must <= 0;
    }

    // pass 0 - уголь, 1 - доски, 2 - брёвна: ценное (огненные стержни, лава) печке не скармливаем.
    private static boolean fits(ItemStack stack, int pass) {
        return switch (pass) {
            case 0 -> stack.is(Items.COAL) || stack.is(Items.CHARCOAL);
            case 1 -> WoodenThings.plank(stack);
            default -> WoodenThings.log(stack);
        };
    }

    private static Item bestFuel(Container sack, int pass) {
        Item best = null;
        int most = 0;
        for (int i = 0; i < sack.getContainerSize(); i++) {
            ItemStack stack = sack.getItem(i);
            if (!stack.isEmpty() && stack.getComponentsPatch().isEmpty() && fits(stack, pass) && stack.getCount() > most) {
                best = stack.getItem();
                most = stack.getCount();
            }
        }

        return best;
    }

    /** Сколько готового output лежит в выходе печки. */
    public static int ready(Container furnace, Item output) {
        ItemStack exit = furnace.getItem(Furnace.EXIT);
        return exit.is(output) ? exit.getCount() : 0;
    }

    /** Осталось ли что-то во входе печки. */
    public static int waiting(Container furnace) {
        return furnace.getItem(Furnace.ENTRANCE).getCount();
    }

    /** Забрать из выхода печки в мешок до howMany штук output (чужое там не берёт). Сколько взял. */
    public static int take(BoryaEntity who, Container furnace, Item output, int howMany) {
        ItemStack exit = furnace.getItem(Furnace.EXIT);
        if (!exit.is(output) || howMany <= 0) {
            return 0;
        }

        int want = Math.min(howMany, exit.getCount());
        ItemStack remainder = who.stow(exit.split(want));
        if (!remainder.isEmpty()) {
            exit.grow(remainder.getCount());
        }

        furnace.setChanged();
        return want - remainder.getCount();
    }

    /** Забрать обратно до howMany штук невыплавленного входа (заказ отменили или нет топлива). Сколько взял. */
    public static int takeBack(BoryaEntity who, Container furnace, Item input, int howMany) {
        ItemStack entrance = furnace.getItem(Furnace.ENTRANCE);
        if (!entrance.is(input) || howMany <= 0) {
            return 0;
        }

        int want = Math.min(howMany, entrance.getCount());
        ItemStack remainder = who.stow(entrance.split(want));
        if (!remainder.isEmpty()) {
            entrance.grow(remainder.getCount());
        }

        furnace.setChanged();
        return want - remainder.getCount();
    }

    /**
     * Сколько штук во входе печки ещё его: ждал expected готового, ready уже в выходе, из одной штуки входа выходит
     * made. Остальное во входе (waiting) доложил игрок.
     */
    static int ownInput(int expected, int ready, int waiting, int made) {
        int notReady = Math.max(0, expected - ready);
        int inputs = (notReady + made - 1) / made;
        return Math.min(inputs, waiting);
    }

    /** Сколько готового ещё ждать из печки: забрал took готового и tookBack входа (мешок полон, взял не всё). */
    static int stillExpected(int expected, int took, int tookBack, int made) {
        return Math.max(0, expected - took - tookBack * made);
    }
}
