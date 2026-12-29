package net.donila.friend.task;

/** Что делать с начатой плавкой железа, когда к её печке сейчас нельзя: печка заперта или в незагруженном чанке. */
enum SmelterWait {
    /** Печка доступна: плавка идёт как обычно. */
    USE,
    /** Помнить плавку и ждать, другую печку не искать. */
    WAIT,
    /** Забыть плавку: железо остаётся в печке, а плавить можно в другой. */
    FORGET;

    /** Дальше этого от дома (по горизонтали) печка у дома не считается. */
    static final double FAR_FROM_HOME = 48.0;
    /** Столько тиков ждёт запертую печку - игровые сутки. */
    static final int LOCKED_LIMIT = 24000;

    /**
     * own - в печке его железо или ему ещё должны; leftBehind - он дома, а печка не здесь ({@link #leftBehind});
     * lockedTicks - сколько тиков видел её запертой. Незагруженная ждёт не по времени: ушёл в шахту или за игроком -
     * запись остаётся. Забывает её, только когда вернулся домой, а печка не здесь (прежний дом, времянка), и чанк печки
     * тут не важен: его держит загруженным он сам, пока смотрит на свою плавку.
     */
    static SmelterWait decide(boolean loaded, boolean locked, boolean own, boolean leftBehind, int lockedTicks) {
        if (!locked && leftBehind) {
            return FORGET;
        } else if (loaded && !locked) {
            return USE;
        } else if (!own) {
            return FORGET;
        } else if (!loaded) {
            return WAIT;
        } else {
            return lockedTicks >= LOCKED_LIMIT ? FORGET : WAIT;
        }
    }

    /**
     * Он у дома, а печка от дома далеко: начатую в ней плавку он забывает и новую в ней не начинает (Furnace.choice).
     * К дому он при этом ближе, чем к печке: у печки чуть дальше FAR_FROM_HOME он плавит как обычно.
     */
    static boolean leftBehind(double fromHome, double fromFurnace, double furnaceFromHome) {
        return fromHome <= FAR_FROM_HOME && fromHome < fromFurnace && furnaceFromHome > FAR_FROM_HOME;
    }
}
