package com.pulsewatch.engine;

import com.pulsewatch.monitor.MonitorSchedule;
import com.pulsewatch.monitor.MonitorService;
import com.pulsewatch.monitor.MonitorTarget;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Looks for due monitors every second and checks them on a fixed pool of workers. */
@Component
class MonitoringEngine {

    private static final Logger log = LoggerFactory.getLogger(MonitoringEngine.class);

    private final MonitorSchedule schedule;
    private final HttpChecker checker;
    private final CheckHistory history;
    private final MonitorService monitors;
    private final int workers;
    private final ExecutorService executor;
    private final AtomicInteger running = new AtomicInteger();

    MonitoringEngine(MonitorSchedule schedule, HttpChecker checker, CheckHistory history,
                     MonitorService monitors, EngineProperties properties) {
        this.schedule = schedule;
        this.checker = checker;
        this.history = history;
        this.monitors = monitors;
        this.workers = properties.workers();
        this.executor = Executors.newFixedThreadPool(workers);
    }

    /** Claims only as many monitors as there are idle workers, so a claimed check starts at once. */
    @Scheduled(fixedDelay = 1000)
    void runDueChecks() {
        int idle = workers - running.get();
        if (idle <= 0) {
            return;
        }
        for (MonitorTarget target : schedule.claimDue(idle)) {
            running.incrementAndGet();
            executor.execute(() -> run(target));
        }
    }

    private void run(MonitorTarget target) {
        try {
            history.record(target.id(), checker.check(target));
        } catch (InterruptedException e) {
            // Shutting down: record nothing, because the endpoint did not fail.
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            if (monitors.exists(target.id())) {
                log.error("Could not complete the check of monitor {}", target.id(), e);
            } // otherwise it was deleted during the check
        } finally {
            running.decrementAndGet();
        }
    }

    @PreDestroy
    void stop() throws InterruptedException {
        executor.shutdownNow();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }
}
