package net.donila.friend.task;

/** Что делать у печки со своей плавкой, когда огонь погас, а топливо в неё не положить. */
enum DeadFurnace {
    /** Огонь есть: плавка идёт как обычно. */
    BURNS,
    /** В печке ни руды, ни слитков: плавку забыть. */
    FORGET,
    /** Забрать свои готовые слитки сразу, даже если на первую вещь их мало. */
    TAKE,
    /** Оставить всё в печке, помнить и не подходить, пока нечего менять ({@link #retry}). */
    WAIT;

    /** Столько тиков не подходит, если ничего не изменилось. */
    static final long PAUSE = 6000L;

    /** ore и ingots - всего железа в печке, mine - сколько там его, bagTakes - мешок примет слиток. */
    static DeadFurnace decide(int fire, int ore, int ingots, int mine, boolean bagTakes) {
        if (ore <= 0 && ingots <= 0) {
            return FORGET;
        } else if (fire > 0) {
            return BURNS;
        } else {
            return Math.min(ingots, mine) > 0 && bagTakes ? TAKE : WAIT;
        }
    }

    /**
     * Есть ли смысл подойти снова раньше срока. Топливо - только если огня нет и слот его примет. В мешке - только
     * новое: то, что было при прошлой попытке, не помогло. В сундуке - и прежнее, если в мешке топлива не было: за ним
     * он ещё не ходил.
     */
    static boolean retry(Seen before, Seen now) {
        if (!before.fuel.equals(now.fuel) || before.fuelCount != now.fuelCount) {
            return true;
        }

        if (now.ready > 0 && now.bagTakes) {
            return true;
        }

        // Слитки ждут места в мешке: от того, что в печке их стало больше, места не прибавилось.
        boolean bagFull = now.ready > 0;
        if (!bagFull && (before.ore != now.ore || before.ingots != now.ingots)) {
            return true;
        }

        boolean chestHelps = now.chestFuel && (!before.chestFuel || before.bagFuel <= 0);
        return !now.burns && now.fuelFits && (now.bagFuel > before.bagFuel || chestHelps);
    }

    /**
     * Тогда топить из мешка было нечем (heated), а теперь есть чем (heatsNow): доскам из брёвен нашлось место, или
     * вместо брёвен дали уголь. Числом bagFuel это не видно: брёвен было 128 в досках, угля стало 16.
     */
    static boolean heatsAgain(boolean heated, boolean heatsNow, Seen now) {
        return !heated && heatsNow && !now.burns && now.fuelFits;
    }

    /**
     * Что он видел: fuel и fuelCount - слот топлива, ready - его готовые слитки, burns - огонь есть, fuelFits - слот
     * примет уголь или доски, bagFuel - топливо в мешке, chestFuel - есть ли оно в сундуке дома (кроме того, до
     * которого он не дошёл), bagTakes - мешок примет слиток.
     */
    record Seen(
        String fuel, int fuelCount, int ore, int ingots, int ready, boolean burns,
        boolean fuelFits, int bagFuel, boolean chestFuel, boolean bagTakes
    ) {
    }
}
