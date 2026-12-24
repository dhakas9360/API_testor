package com.pulsewatch.monitor;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface MonitorRepository extends JpaRepository<Monitor, Long> {

    List<Monitor> findByEnabledTrueAndNextCheckAtLessThanEqualOrderByNextCheckAt(Instant now, Limit limit);

    /** Returns 1 for the single caller that moves the schedule on from {@code seen}, and 0 for any other. */
    @Modifying
    @Query("update Monitor m set m.nextCheckAt = :next where m.id = :id and m.nextCheckAt = :seen")
    int claim(Long id, Instant seen, Instant next);

    @Modifying(flushAutomatically = true)
    @Query("update Monitor m set m.nextCheckAt = :at where m.id = :id")
    void scheduleAt(Long id, Instant at);
}
