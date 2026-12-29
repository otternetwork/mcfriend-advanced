package net.donila.friend.skills;

/**
 * Клиент: какие снимки навыков новее его собственных запросов.
 *
 * <p>Сервер в каждом снимке пишет, сколько запросов этого игрока он уже обработал. Пока это число меньше
 * отправленного, снимок старый, сколько бы времени ни прошло. Потерянный запрос от очень медленного по одному
 * числу не отличить, поэтому ожидание ограничено {@link #LOST_AFTER_MS}: дольше соединение всё равно не живёт
 * без данных от сервера. После этого счёт сверяется с сервером заново, и следующие покупки снова под защитой.
 * Последний отклонённый снимок хранится до конца ожидания: сервер шлёт новый, только когда что-то поменялось.
 */
final class SkillReplies<S> {
    /** Столько же клиент Minecraft ждёт данных от сервера, прежде чем разорвать соединение. */
    static final long LOST_AFTER_MS = 30000L;

    private int requested;
    private boolean waiting;
    /** С какого времени есть запросы без ответа. Новые запросы это время не сдвигают. */
    private long waitingSinceMs;
    /** Последний отклонённый снимок и сколько запросов в нём учтено. */
    private S rejected;
    private int rejectedAnswered;

    /** Запрос отправлен. Если отправка сорвалась, вызывать не нужно: ответа на него не будет. */
    synchronized void requestSent(long nowMs) {
        this.requested++;
        if (!this.waiting) {
            this.waiting = true;
            this.waitingSinceMs = nowMs;
        }
    }

    /** Можно ли показать снимок, в котором учтено столько запросов. Отклонённый запоминается. */
    synchronized boolean accept(S snapshot, int answered, long nowMs) {
        if (answered < this.requested && this.waiting && !this.waitIsOver(nowMs)) {
            this.rejected = snapshot;
            this.rejectedAnswered = answered;
            return false;
        }

        this.countFrom(answered);
        return true;
    }

    /** Ответа так и нет: отдаёт последний отклонённый снимок, его пора показать. Иначе {@code null}. */
    synchronized S takeOverdue(long nowMs) {
        if (this.rejected == null || !this.waitIsOver(nowMs)) {
            return null;
        }

        S overdue = this.rejected;
        this.countFrom(this.rejectedAnswered);
        return overdue;
    }

    /** Новое соединение или конец старого. Загрузчик может сообщить о нём и из сетевого потока. */
    synchronized void reset() {
        this.countFrom(0);
    }

    private boolean waitIsOver(long nowMs) {
        return nowMs - this.waitingSinceMs >= LOST_AFTER_MS;
    }

    private void countFrom(int answered) {
        this.requested = answered;
        this.waiting = false;
        this.rejected = null;
    }
}
