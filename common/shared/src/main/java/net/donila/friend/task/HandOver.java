package net.donila.friend.task;

import java.util.function.Consumer;
import java.util.function.Predicate;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Отдать игроку прямо в инвентарь, а не броском. Нужно на земле колонии, закрытой этому игроку ({@link Colonies}):
 * подобрать брошенное MineColonies ему там не даёт. На открытой земле и без MineColonies Боря бросает, как всегда.
 */
public final class HandOver {
    /** Дальше брошенное до игрока и так не долетает: в инвентарь через полколонии не кладём. */
    private static final double REACH = 16.0;

    private HandOver() {
    }

    /** Бросать этому игроку без толку: он рядом, жив, не в творческом, а земля, где он стоит, ему закрыта. */
    public static boolean closed(BoryaEntity who, Player to) {
        return to != null && to.distanceTo(who) <= REACH && closedLand(who, to);
    }

    /** То же на любом расстоянии, и для вещи one у него нет места: нести её рано. */
    public static boolean full(BoryaEntity who, Player to, ItemStack one) {
        return !fits(to, one) && closedLand(who, to);
    }

    private static boolean closedLand(BoryaEntity who, Player to) {
        // Мёртвый или вышедший из игры (старый объект игрока) положенное в инвентарь потерял бы.
        if (to.level() != who.level() || !to.isAlive() || to.isCreative() || to.isSpectator()) {
            return false;
        }

        // Боря мог перенестись к игроку в этом же тике: землю вокруг спросить заново.
        Colonies.arrive(who);
        return Colonies.closedTo(who, to.getUUID(), to.blockPosition());
    }

    private static boolean fits(Player to, ItemStack one) {
        return to.getInventory().getFreeSlot() >= 0 || to.getInventory().getSlotWithRemainingSpace(one) >= 0;
    }

    /** Вместо {@link Toss#underFeet}: вещь уже вынута из мешка или руки. Ответ - сколько отдал или бросил. */
    public static int underFeet(BoryaEntity who, ItemStack what, Player to) {
        if (closed(who, to)) {
            return give(who, what, to);
        }

        Toss.underFeet(who, what, to.position());
        return what.getCount();
    }

    /** Вместо {@link Toss#toss}: то же, но бросок в точку where, а to может быть null. */
    public static int toss(BoryaEntity who, ItemStack what, Player to, Vec3 where) {
        if (closed(who, to)) {
            return give(who, what, to);
        }

        Toss.toss(who, what, where);
        return what.getCount();
    }

    /**
     * Вещь what - в инвентарь. Что не влезло, остаётся в мешке, а нет места и там - падает к ногам, как при броске.
     * Саму what не меняет. Ответ - сколько отдал.
     */
    private static int give(BoryaEntity who, ItemStack what, Player to) {
        ItemStack rest = what.copy();
        to.getInventory().add(rest);
        int given = what.getCount() - rest.getCount();
        if (!rest.isEmpty()) {
            Toss.underFeet(who, who.stow(rest), to.position());
        }

        if (given > 0) {
            who.swing(InteractionHand.MAIN_HAND);
        }

        return given;
    }

    /** Из мешка в инвентарь, не больше howMany подходящих под what. Ответ - сколько отдал. */
    static int give(BoryaEntity who, Player to, Predicate<ItemStack> what, int howMany) {
        int given = fromBag(who.bag(), what, howMany, part -> to.getInventory().add(part));
        if (given > 0) {
            who.swing(InteractionHand.MAIN_HAND);
        }

        return given;
    }

    /** receiver забирает из переданной ему стопки, сколько может; остаток возвращается в ту же ячейку. */
    static int fromBag(Container bag, Predicate<ItemStack> what, int howMany, Consumer<ItemStack> receiver) {
        int given = 0;
        for (int slot = 0; slot < bag.getContainerSize() && given < howMany; slot++) {
            ItemStack there = bag.getItem(slot);
            if (there.isEmpty() || !what.test(there)) {
                continue;
            }

            int offered = Math.min(there.getCount(), howMany - given);
            ItemStack part = there.split(offered);
            boolean whole = there.isEmpty();
            if (whole) {
                bag.setItem(slot, ItemStack.EMPTY);
            }

            receiver.accept(part);
            given += offered - part.getCount();
            if (!part.isEmpty() && whole) {
                bag.setItem(slot, part);
            } else if (!part.isEmpty()) {
                there.grow(part.getCount());
            }
        }

        bag.setChanged();
        return given;
    }
}
