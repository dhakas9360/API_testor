package com.pulsewatch.engine;

import com.pulsewatch.common.Text;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "check_results")
class CheckResult {

    private static final int MAX_ERROR_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long monitorId;

    @Column(nullable = false)
    private Instant checkedAt;

    @Column(nullable = false)
    private boolean successful;

    private Integer statusCode;

    @Column(nullable = false)
    private long latencyMs;

    @Column(length = MAX_ERROR_LENGTH)
    private String error;

    protected CheckResult() {
        // for JPA
    }

    CheckResult(Long monitorId, CheckOutcome outcome) {
        this.monitorId = monitorId;
        this.checkedAt = outcome.checkedAt();
        this.successful = outcome.successful();
        this.statusCode = outcome.statusCode();
        this.latencyMs = outcome.latencyMs();
        this.error = Text.truncate(outcome.error(), MAX_ERROR_LENGTH);
    }

    Long getId() {
        return id;
    }

    Instant getCheckedAt() {
        return checkedAt;
    }

    boolean isSuccessful() {
        return successful;
    }

    Integer getStatusCode() {
        return statusCode;
    }

    long getLatencyMs() {
        return latencyMs;
    }

    String getError() {
        return error;
    }
}
