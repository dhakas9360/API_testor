package com.pulsewatch.monitor;

/** What the monitoring engine needs to check one monitor. */
public record MonitorTarget(Long id, String url, CheckMethod method, int expectedStatus, int timeoutMs) {
}
