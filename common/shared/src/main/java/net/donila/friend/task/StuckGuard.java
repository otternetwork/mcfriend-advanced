package net.donila.friend.task;

/**
 * Считает, сколько Боря хочет идти и не сходит с места. Только для записи в лог: раз за одно застревание.
 * По мотивам Velcheor137/borya_ai diagnostics/StuckGuard (85356ac).
 */
final class StuckGuard {
    /** Полминуты на одном месте при живой цели пути. */
    static final int LONG = 600;
    /** Дальше этого от отметки - уже сдвинулся, застревание кончилось. */
    static final double NEAR = 1.5;
    private double markX;
    private double markY;
    private double markZ;
    private int walkTicks;
    private boolean told;

    /**
     * @param walks у него в этот тик есть цель, куда идти
     * @return {@code true} один раз, когда полминуты ходьбы прошли на одном месте; снова - только после того, как
     *     он сдвинется дальше {@link #NEAR}
     */
    boolean stuck(double nowX, double nowY, double nowZ, boolean walks) {
        double dx = nowX - this.markX;
        double dy = nowY - this.markY;
        double dz = nowZ - this.markZ;
        if (dx * dx + dy * dy + dz * dz > NEAR * NEAR) {
            this.markX = nowX;
            this.markY = nowY;
            this.markZ = nowZ;
            this.walkTicks = 0;
            this.told = false;
            return false;
        }
        // Без цели пути счёт с нуля: короткие попытки пройти, разбросанные по безделью дома, - не застревание.
        if (!walks) {
            this.walkTicks = 0;
            return false;
        }
        if (this.told) {
            return false;
        }
        if (++this.walkTicks >= LONG) {
            this.told = true;
            return true;
        }
        return false;
    }
}
