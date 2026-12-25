package com.pulsewatch.monitor;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** An API endpoint that PulseWatch watches. Only changed columns are written, so an edit can't undo a pause. */
@Entity
@DynamicUpdate
@Table(name = "monitors")
public class Monitor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long ownerId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 2048)
    private String url;

    // Without the explicit VARCHAR, Hibernate expects a native ENUM column on MySQL.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "http_method", nullable = false, length = 10)
    private CheckMethod method;

    @Column(nullable = false)
    private int expectedStatus;

    @Column(nullable = false)
    private int intervalSeconds;

    @Column(nullable = false)
    private int timeoutMs;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private boolean pausedByPlan;

    // Advanced only by MonitorRepository.claim, so saving an entity can never undo a claim.
    @Column(nullable = false, updatable = false)
    private Instant nextCheckAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @ElementCollection
    @CollectionTable(name = "monitor_headers", joinColumns = @JoinColumn(name = "monitor_id"))
    @MapKeyColumn(name = "name", length = 100)
    @Column(name = "encrypted_value", nullable = false, length = 8000)
    @BatchSize(size = 100)
    private Map<String, String> encryptedHeaders = new HashMap<>();

    protected Monitor() {
        // for JPA
    }

    public Monitor(Long ownerId, String name, String url, CheckMethod method,
                   int expectedStatus, int intervalSeconds, int timeoutMs) {
        this.ownerId = ownerId;
        this.name = name;
        this.url = url;
        this.method = method;
        this.expectedStatus = expectedStatus;
        this.intervalSeconds = intervalSeconds;
        this.timeoutMs = timeoutMs;
    }

    @PrePersist
    void onCreate() {
        createdAt = now();
        updatedAt = createdAt;
        nextCheckAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = now();
    }

    void edit(String name, String url, CheckMethod method, int expectedStatus, int intervalSeconds, int timeoutMs) {
        this.name = name;
        this.url = url;
        this.method = method;
        this.expectedStatus = expectedStatus;
        this.intervalSeconds = intervalSeconds;
        this.timeoutMs = timeoutMs;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.pausedByPlan = false; // from now on it is the customer's own choice
    }

    void setEncryptedHeaders(Map<String, String> headers) {
        // Copied because the given map may ignore case, and "TOKEN" must go when it is renamed to "token".
        encryptedHeaders.keySet().retainAll(Set.copyOf(headers.keySet()));
        encryptedHeaders.putAll(headers);
    }

    /** Truncated to the precision of DATETIME(6), so responses match what is stored. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public Long getId() {
        return id;
    }

    Long getOwnerId() {
        return ownerId;
    }

    public String getName() {
        return name;
    }

    public String getUrl() {
        return url;
    }

    public CheckMethod getMethod() {
        return method;
    }

    public int getExpectedStatus() {
        return expectedStatus;
    }

    public int getIntervalSeconds() {
        return intervalSeconds;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public boolean isEnabled() {
        return enabled;
    }

    boolean isPausedByPlan() {
        return pausedByPlan;
    }

    Map<String, String> getEncryptedHeaders() {
        return encryptedHeaders;
    }

    public Instant getNextCheckAt() {
        return nextCheckAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
