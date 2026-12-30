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
     * Есть ли смысл подойти снова раньше срока. Топливо в мешке или сундуке - только новое и только если слот его
     * примет: то, что было при прошлой попытке, не помогло.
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

        return now.fuelFits && (now.bagFuel > before.bagFuel || now.chestFuel && !before.chestFuel);
    }

    /**
     * Что он видел: fuel и fuelCount - слот топлива, ready - его готовые слитки, fuelFits - слот примет уголь или
     * доски, bagFuel - топливо в мешке, chestFuel - есть ли оно в сундуке дома, bagTakes - мешок примет слиток.
     */
    record Seen(
        String fuel, int fuelCount, int ore, int ingots, int ready, boolean fuelFits, int bagFuel, boolean chestFuel, boolean bagTakes
    ) {
    }
}
