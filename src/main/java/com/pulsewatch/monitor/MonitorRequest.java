package com.pulsewatch.monitor;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * Registers or edits a monitor. Only name and url are required; anything else left out gets a default.
 *
 * @param headers sent with every check; when editing, see {@link RequestHeaders#encryptChanges}
 */
public record MonitorRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 2048) @HttpUrl String url,
        CheckMethod method,
        @Min(100) @Max(599) Integer expectedStatus,
        @Min(60) @Max(86_400) Integer intervalSeconds,
        @Min(100) @Max(30_000) Integer timeoutMs,
        Map<String, String> headers) {

    public MonitorRequest {
        method = method == null ? CheckMethod.GET : method;
        expectedStatus = expectedStatus == null ? 200 : expectedStatus;
        intervalSeconds = intervalSeconds == null ? 60 : intervalSeconds;
        timeoutMs = timeoutMs == null ? 5_000 : timeoutMs;
    }
}
