package com.pulsewatch.incident;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A period in which a monitored endpoint kept failing. */
@Entity
@Table(name = "incidents")
class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long monitorId;

    /** The monitor's id while open, null once resolved. Unique, so a monitor has at most one open incident. */
    @Column(unique = true)
    private Long openMonitorId;

    /** Time of the first failed check. */
    @Column(nullable = false, updatable = false)
    private Instant startedAt;

    /** Time of the failed check that reached the threshold. */
    @Column(nullable = false, updatable = false)
    private Instant detectedAt;

    private Instant resolvedAt;

    @Column(nullable = false, updatable = false, length = 500)
    private String reason;

    protected Incident() {
        // for JPA
    }

    Incident(Long monitorId, Instant startedAt, Instant detectedAt, String reason) {
        this.monitorId = monitorId;
        this.openMonitorId = monitorId;
        this.startedAt = startedAt;
        this.detectedAt = detectedAt;
        this.reason = reason;
    }

    void resolve(Instant at) {
        resolvedAt = at;
        openMonitorId = null;
    }

    Long getId() {
        return id;
    }

    Long getMonitorId() {
        return monitorId;
    }

    Instant getStartedAt() {
        return startedAt;
    }

    Instant getDetectedAt() {
        return detectedAt;
    }

    Instant getResolvedAt() {
        return resolvedAt;
    }

    String getReason() {
        return reason;
    }
}
