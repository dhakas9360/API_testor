package com.pulsewatch.monitor;

import static org.assertj.core.api.Assertions.assertThat;

import com.pulsewatch.TestDatabase;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(properties = "pulsewatch.scheduling.enabled=false")
@AutoConfigureMockMvc // unused here, but lets this class share MonitorApiTest's application context
@ActiveProfiles("h2")
class MonitorScheduleTest {

    @Autowired
    private MonitorSchedule schedule;

    @Autowired
    private MonitorRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clear() {
        TestDatabase.clear(jdbc);
    }

    @Test
    void newMonitorIsDueAtOnceAndThenAfterItsInterval() {
        Monitor monitor = save();

        assertThat(schedule.claimDue(10)).extracting(MonitorTarget::id).containsExactly(monitor.getId());
        assertThat(schedule.claimDue(10)).isEmpty();
        assertThat(nextCheck(monitor)).isEqualTo(monitor.getNextCheckAt().plusSeconds(60));
    }

    @Test
    void checksMissedDuringDowntimeAreSkipped() {
        Monitor monitor = save();
        jdbc.update("UPDATE monitors SET next_check_at = '2020-01-01 00:00:00'");

        Instant before = Instant.now();
        assertThat(schedule.claimDue(10)).hasSize(1);
        assertThat(schedule.claimDue(10)).isEmpty();
        assertThat(nextCheck(monitor)).isBetween(before.plusSeconds(59), Instant.now().plusSeconds(61));
    }

    @Test
    void disabledMonitorIsNeverDue() {
        save();
        jdbc.update("UPDATE monitors SET enabled = FALSE");

        assertThat(schedule.claimDue(10)).isEmpty();
    }

    @Test
    void respectsTheMaximum() {
        save();
        save();
        save();

        assertThat(schedule.claimDue(2)).hasSize(2);
        assertThat(schedule.claimDue(2)).hasSize(1);
    }

    @Test
    void concurrentCallersNeverGetTheSameCheck() throws Exception {
        for (int i = 0; i < 20; i++) {
            save();
        }
        int callers = 5;
        CyclicBarrier start = new CyclicBarrier(callers);
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        try {
            List<Future<List<MonitorTarget>>> futures = new ArrayList<>();
            for (int i = 0; i < callers; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return schedule.claimDue(20);
                }));
            }
            List<Long> claimed = new ArrayList<>();
            for (Future<List<MonitorTarget>> future : futures) {
                future.get().forEach(target -> claimed.add(target.id()));
            }
            assertThat(claimed).hasSize(20).doesNotHaveDuplicates();
        } finally {
            pool.shutdownNow();
        }
    }

    private Monitor save() {
        return repository.save(new Monitor(TestDatabase.operatorId(jdbc), "API", "https://example.com", CheckMethod.GET, 200, 60, 5000));
    }

    private Instant nextCheck(Monitor monitor) {
        return repository.findById(monitor.getId()).orElseThrow().getNextCheckAt();
    }
}
