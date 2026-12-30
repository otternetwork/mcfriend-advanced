package net.donila.friend.report;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** One report per player in {@link #MILLIS}. A dropped connection can be forgotten from another thread. */
final class ReportPause {
    static final long MILLIS = 10_000L;
    private final Map<UUID, Long> lastReport = new ConcurrentHashMap<>();

    boolean allows(UUID player, long nowMillis) {
        Long before = this.lastReport.get(player);
        if (before != null && nowMillis - before < MILLIS) {
            return false;
        }
        this.lastReport.put(player, nowMillis);
        return true;
    }

    void forget(UUID player) {
        this.lastReport.remove(player);
    }
}
