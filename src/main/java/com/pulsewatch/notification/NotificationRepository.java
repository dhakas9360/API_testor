package com.pulsewatch.notification;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByStatusAndNextAttemptAtLessThanEqualOrderById(
            NotificationStatus status, Instant now, Limit limit);

    /**
     * Counts the attempt and schedules the following one before anything is sent. Returns 1 for the
     * single caller that wins. If that caller crashes, the email is tried again at {@code nextAttemptAt}.
     */
    @Transactional
    @Modifying
    @Query("""
            update Notification n set n.attempts = n.attempts + 1, n.nextAttemptAt = :nextAttemptAt
            where n.id = :id and n.attempts = :attempts
              and n.status = com.pulsewatch.notification.NotificationStatus.PENDING""")
    int claim(Long id, int attempts, Instant nextAttemptAt);

    @Transactional
    @Modifying
    @Query("""
            update Notification n set n.status = com.pulsewatch.notification.NotificationStatus.SENT,
                n.sentAt = :sentAt, n.lastError = null
            where n.id = :id""")
    void markSent(Long id, Instant sentAt);

    @Transactional
    @Modifying
    @Query("update Notification n set n.status = :status, n.lastError = :error where n.id = :id")
    void recordFailure(Long id, NotificationStatus status, String error);
}
