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
     * own - в печке его железо или ему ещё должны; atHome - он сам сейчас у дома; furnaceFromHome - от печки до этого
     * дома; lockedTicks - сколько тиков видел её запертой. Незагруженная ждёт не по времени: ушёл в шахту или за
     * игроком - запись остаётся. Забывает её, только когда вернулся домой, а печка не здесь (прежний дом, времянка).
     */
    static SmelterWait decide(
        boolean loaded, boolean locked, boolean own, boolean atHome, double furnaceFromHome, int lockedTicks
    ) {
        if (loaded && !locked) {
            return USE;
        } else if (!own) {
            return FORGET;
        } else if (!loaded) {
            return atHome && furnaceFromHome > FAR_FROM_HOME ? FORGET : WAIT;
        } else {
            return lockedTicks >= LOCKED_LIMIT ? FORGET : WAIT;
        }
    }
}
