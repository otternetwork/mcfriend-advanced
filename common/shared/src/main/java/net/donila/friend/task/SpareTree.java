package net.donila.friend.task;

import net.donila.friend.box.Box;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * Сколько дерева из мешка лишнее: 2 палки и 3 доски набора с собой он оставляет. Одно правило и для выбора сундука, и
 * для укладки (MakesThings): иначе он ходил бы к сундуку, где есть место только под то, что он не отдаёт.
 */
record SpareTree(int log, int plank, int stick) {
    private static final int KEEPS_PLANKS = 3;
    private static final int KEEPS_STICKS = 2;

    static SpareTree of(Container bag) {
        return over(Box.count(bag, WoodenThings::log), Box.count(bag, WoodenThings::plank),
            Box.count(bag, WoodenThings::stick), WoodenThings.setNeed(), WoodenThings.setWithPlanks());
    }

    /** log, plank, stick - что есть; keepsSticks, keepsPlanks - нужны ли набору палки и доски. */
    static SpareTree over(int log, int plank, int stick, boolean keepsSticks, boolean keepsPlanks) {
        return new SpareTree(log, Math.max(0, plank - (keepsPlanks ? KEEPS_PLANKS : 0)),
            Math.max(0, stick - (keepsSticks ? KEEPS_STICKS : 0)));
    }

    /** К сундуку идти стоит: лишних палок одних для этого мало. */
    boolean worthTrip() {
        return this.log > 0 || this.plank > 0;
    }

    /** Из такого стека он что-то отдаст. */
    boolean gives(ItemStack stack) {
        return this.log > 0 && WoodenThings.log(stack)
            || this.plank > 0 && WoodenThings.plank(stack)
            || this.stick > 0 && WoodenThings.stick(stack);
    }

    /** Переложить лишнее в сундук. Сколько переложил. */
    int moveInto(Container bag, Container chest) {
        return Box.move(bag, chest, WoodenThings::log, this.log)
            + Box.move(bag, chest, WoodenThings::plank, this.plank)
            + Box.move(bag, chest, WoodenThings::stick, this.stick);
    }
}
