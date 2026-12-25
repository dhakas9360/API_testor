package com.pulsewatch.monitor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface MonitorRepository extends JpaRepository<Monitor, Long> {

    long countByOwnerId(Long ownerId);

    long countByOwnerIdAndEnabledTrue(Long ownerId);

    List<Monitor> findByOwnerIdOrderById(Long ownerId);

    Optional<Monitor> findByIdAndOwnerId(Long id, Long ownerId);

    List<Monitor> findByEnabledTrueAndNextCheckAtLessThanEqualOrderByNextCheckAt(Instant now, Limit limit);

    /** Returns 1 for the single caller that moves the schedule on from {@code seen}, and 0 for any other. */
    @Modifying
    @Query("update Monitor m set m.nextCheckAt = :next where m.id = :id and m.nextCheckAt = :seen")
    int claim(Long id, Instant seen, Instant next);

    @Modifying(flushAutomatically = true)
    @Query("update Monitor m set m.nextCheckAt = :at where m.id = :id")
    void scheduleAt(Long id, Instant at);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Monitor m set m.enabled = false, m.pausedByPlan = true where m.id in :ids")
    void pauseForPlan(List<Long> ids);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Monitor m set m.enabled = true, m.pausedByPlan = false, m.nextCheckAt = :at where m.id in :ids")
    void resumeForPlan(List<Long> ids, Instant at);
}
