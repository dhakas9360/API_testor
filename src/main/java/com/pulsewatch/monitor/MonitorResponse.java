package com.pulsewatch.monitor;

import java.time.Instant;

public record MonitorResponse(
        Long id,
        String name,
        String url,
        CheckMethod method,
        int expectedStatus,
        int intervalSeconds,
        int timeoutMs,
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
                monitor.isEnabled(),
                monitor.getCreatedAt(),
                monitor.getUpdatedAt());
    }
}
