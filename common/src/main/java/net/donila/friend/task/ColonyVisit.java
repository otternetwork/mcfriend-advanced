package net.donila.friend.task;

/** Один заход Бори на закрытую землю колонии: объясняет, почему бросил работу, один раз за заход. */
final class ColonyVisit {
    /** Столько тиков снаружи - и следующий заход уже новый: работа у границы не должна повторять реплику. */
    static final long LEFT = 1200L;
    private long lastInside;
    private boolean told;

    void inside(long now) {
        if (now - this.lastInside >= LEFT) {
            this.told = false;
        }

        this.lastInside = now;
    }

    boolean told() {
        return this.told;
    }

    void tell() {
        this.told = true;
    }
}
