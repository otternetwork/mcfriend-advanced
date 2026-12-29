package net.donila.friend.skills;

/**
 * Клиент: какие снимки навыков новее его собственных запросов.
 *
 * <p>Сервер в каждом снимке пишет, сколько запросов этого игрока он уже обработал. Пока это число меньше
 * отправленного, снимок старый, сколько бы времени ни прошло. Потерянный запрос от очень медленного по одному
 * числу не отличить, поэтому ожидание ограничено {@link #LOST_AFTER_MS}: дольше соединение всё равно не живёт
 * без данных от сервера. После этого счёт сверяется с сервером заново, и следующие покупки снова под защитой.
 */
final class SkillReplies {
    /** Столько же клиент Minecraft ждёт данных от сервера, прежде чем разорвать соединение. */
    static final long LOST_AFTER_MS = 30000L;

    private int requested;
    private boolean waiting;
    /** С какого времени есть запросы без ответа. Новые запросы это время не сдвигают. */
    private long waitingSinceMs;

    /** Запрос отправлен. Если отправка сорвалась, вызывать не нужно: ответа на него не будет. */
    synchronized void requestSent(long nowMs) {
        this.requested++;
        if (!this.waiting) {
            this.waiting = true;
            this.waitingSinceMs = nowMs;
        }
    }

    /** Можно ли показать снимок, в котором учтено столько запросов. */
    synchronized boolean accept(int answered, long nowMs) {
        boolean older = answered < this.requested;
        if (older && this.waiting && nowMs - this.waitingSinceMs < LOST_AFTER_MS) {
            return false;
        }

        this.requested = answered;
        this.waiting = false;
        return true;
    }

    /** Соединение закрыто. Об этом загрузчик может сообщить и из сетевого потока, поэтому класс синхронизирован. */
    synchronized void reset() {
        this.requested = 0;
        this.waiting = false;
    }
}
