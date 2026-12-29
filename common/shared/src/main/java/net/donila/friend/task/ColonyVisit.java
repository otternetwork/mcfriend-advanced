package net.donila.friend.task;

/** Один заход Бори на закрытую землю колонии: объясняет, почему не работает, один раз за заход и за новый заказ. */
final class ColonyVisit {
    /** Столько тиков снаружи - и следующий заход уже новый: работа у границы не должна повторять реплику. */
    static final long LEFT = 1200L;
    /** Столько тиков после брошенного дела фраза ещё ждёт, пока кончится другая. */
    static final long WAITS = 200L;
    private long lastInside;
    private long tellUntil;
    private boolean hadOrder;
    private boolean told;

    /** Стоит на закрытой земле. hasOrder - есть незаконченный заказ игрока: о новом заказе скажет ещё раз. */
    void inside(long now, boolean hasOrder) {
        if (now - this.lastInside >= LEFT) {
            this.told = false;
            this.hadOrder = false;
            this.tellUntil = 0L;
        }

        if (hasOrder && !this.hadOrder) {
            this.told = false;
        }

        this.hadOrder = hasOrder;
        this.lastInside = now;
    }

    /** Бросил дело: надо объяснить. */
    void dropped(long now) {
        this.tellUntil = now + WAITS;
    }

    /** Пора ли объяснять. orderWaits - заказ игрока стоит, потому что здесь работать нельзя. */
    boolean shouldTell(long now, boolean orderWaits) {
        return !this.told && (orderWaits || now < this.tellUntil);
    }

    void tell() {
        this.told = true;
    }
}
