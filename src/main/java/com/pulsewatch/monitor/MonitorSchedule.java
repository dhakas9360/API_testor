package com.pulsewatch.monitor;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Decides which monitors are due. The schedule lives in the database, so it survives restarts. */
@Service
public class MonitorSchedule {

    private final MonitorRepository repository;

    MonitorSchedule(MonitorRepository repository) {
        this.repository = repository;
    }

    /**
     * Returns up to {@code max} due monitors and schedules their next check. Several application
     * instances can call this at once; each due check is handed to only one of them.
     */
    @Transactional
    public List<MonitorTarget> claimDue(int max) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        List<MonitorTarget> claimed = new ArrayList<>();
        for (Monitor monitor : repository.findByEnabledTrueAndNextCheckAtLessThanEqualOrderByNextCheckAt(
                now, Limit.of(max))) {
            Instant next = nextCheck(monitor.getNextCheckAt(), monitor.getIntervalSeconds(), now);
            if (repository.claim(monitor.getId(), monitor.getNextCheckAt(), next) == 1) {
                claimed.add(new MonitorTarget(monitor.getId(), monitor.getUrl(), monitor.getMethod(),
                        monitor.getExpectedStatus(), monitor.getTimeoutMs(), Map.copyOf(monitor.getEncryptedHeaders())));
            }
        }
        return claimed;
    }

    /** Keeps a steady rhythm, but skips checks missed while the application was down. */
    private static Instant nextCheck(Instant due, int intervalSeconds, Instant now) {
        Duration interval = Duration.ofSeconds(intervalSeconds);
        Instant next = due.plus(interval);
        return next.isAfter(now) ? next : now.plus(interval);
    }
}
