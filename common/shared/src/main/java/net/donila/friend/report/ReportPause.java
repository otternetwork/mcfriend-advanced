package net.donila.friend.report;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One report per player in {@link #MILLIS}. Server thread only. */
final class ReportPause {
    static final long MILLIS = 10_000L;
    private final Map<UUID, Long> lastReport = new HashMap<>();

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
