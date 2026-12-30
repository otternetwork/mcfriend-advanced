package net.donila.friend.task;

/**
 * Когда Боре пора греться у огня: раз за вечер и раз за непогоду. Здесь только решения, без мира, поэтому всё
 * проверяется тестом. В сохранение не пишется: после перезахода может посидеть за тот же вечер ещё раз.
 */
final class WarmTimes {
    static final long EVENING_FROM = 10500L;
    static final long EVENING_TO = 12000L;
    /** Столько тиков без осадков, и следующие - уже новая непогода (как NEW_RAIN в RainTalk). */
    static final long NEW_SPELL = 600L;
    static final long BETWEEN = 6000L;
    static final long AGAIN = 1200L;
    static final int ATTEMPTS = 2;
    /** Неудача старше этого к новой не прибавляется: она была в другой вечер или другую непогоду. */
    static final long FAILURE_OLD = 6000L;
    private static final long DAY = 24000L;
    private static final long NEVER = -1L;
    private long usedDay = NEVER;
    private boolean usedSpell;
    private long precipitationWas = NEVER;
    private long satWhen = NEVER;
    private long notEarly;
    private int failures;
    private long failedWhen;

    static boolean evening(long dayTime) {
        long time = Math.floorMod(dayTime, DAY);
        return time >= EVENING_FROM && time <= EVENING_TO;
    }

    /** Идут ли в мире осадки: по этому отличает новую непогоду от прежней. */
    void weather(boolean precipitation, long now) {
        if (precipitation) {
            if (this.precipitationWas == NEVER || now - this.precipitationWas > NEW_SPELL) {
                this.usedSpell = false;
            }

            this.precipitationWas = now;
        }
    }

    /** badWeather - осадки там, где он сейчас. */
    boolean mayGo(long dayTime, long now, boolean badWeather) {
        if (now < this.notEarly || this.satWhen != NEVER && now - this.satWhen < BETWEEN) {
            return false;
        }

        return badWeather && !this.usedSpell || evening(dayTime) && Math.floorDiv(dayTime, DAY) != this.usedDay;
    }

    void sat(long dayTime, long now, boolean badWeather) {
        this.satWhen = now;
        this.failures = 0;
        this.used(dayTime, badWeather);
    }

    /** Места у огня сейчас нет: это не неудача, просто раньше чем через минуту не ищет. */
    void nothing(long now) {
        this.notEarly = now + AGAIN;
    }

    /** Не дошёл или отвлекли по дороге: ещё одна попытка через минуту, потом в этот вечер или непогоду уже нет. */
    void failed(long dayTime, long now, boolean badWeather) {
        if (now - this.failedWhen > FAILURE_OLD) {
            this.failures = 0;
        }

        this.failedWhen = now;
        this.notEarly = now + AGAIN;
        if (++this.failures >= ATTEMPTS) {
            this.failures = 0;
            this.used(dayTime, badWeather);
        }
    }

    private void used(long dayTime, boolean badWeather) {
        if (evening(dayTime)) {
            this.usedDay = Math.floorDiv(dayTime, DAY);
        }

        if (badWeather) {
            this.usedSpell = true;
        }
    }
}
