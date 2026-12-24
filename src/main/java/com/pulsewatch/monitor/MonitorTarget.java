package com.pulsewatch.monitor;

import java.util.Map;

/** What the monitoring engine needs to check one monitor. Header values stay encrypted until they are sent. */
public record MonitorTarget(Long id, String url, CheckMethod method, int expectedStatus, int timeoutMs,
                            Map<String, String> encryptedHeaders) {
}
