package com.pulsewatch.monitor;

import java.time.Instant;
import java.util.List;

/** @param headerNames names only; the values are secret and never leave the server through the API */
public record MonitorResponse(
        Long id,
        String name,
        String url,
        CheckMethod method,
        int expectedStatus,
        int intervalSeconds,
        int timeoutMs,
        List<String> headerNames,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt) {

    static MonitorResponse from(Monitor monitor) {
        return new MonitorResponse(
                monitor.getId(),
                monitor.getName(),
                monitor.getUrl(),
                monitor.getMethod(),
                monitor.getExpectedStatus(),
                monitor.getIntervalSeconds(),
                monitor.getTimeoutMs(),
                monitor.getEncryptedHeaders().keySet().stream().sorted().toList(),
                monitor.isEnabled(),
                monitor.getCreatedAt(),
                monitor.getUpdatedAt());
    }
}
