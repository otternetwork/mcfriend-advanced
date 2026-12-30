package net.donila.friend.task;

import java.util.UUID;

/** Один заход Бори на закрытую землю колонии: объясняет, почему не работает, один раз за заход и за новый заказ. */
final class ColonyVisit {
    /** Столько тиков снаружи - и следующий заход уже новый: работа у границы не должна повторять реплику. */
    static final long LEFT = 1200L;
    /** Столько тиков после брошенного дела фраза ещё ждёт, пока кончится другая. */
    static final long WAITS = 200L;
    private long lastInside;
    private long tellUntil;
    private UUID orderFrom;
    private boolean told;

    /** Стоит на закрытой земле. orderGiver - кто дал незаконченный заказ, или null: о новом заказе скажет ещё раз. */
    void inside(long now, UUID orderGiver) {
        if (now - this.lastInside >= LEFT) {
            this.told = false;
            this.orderFrom = null;
            this.tellUntil = 0L;
        }

        if (orderGiver != null && !orderGiver.equals(this.orderFrom)) {
            this.told = false;
        }

        this.orderFrom = orderGiver;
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
