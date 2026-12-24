package com.pulsewatch.monitor;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Only name and url are required; anything else left out gets a default. */
public record RegisterMonitorRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 2048) @HttpUrl String url,
        CheckMethod method,
        @Min(100) @Max(599) Integer expectedStatus,
        @Min(60) @Max(86_400) Integer intervalSeconds,
        @Min(100) @Max(30_000) Integer timeoutMs) {

    public RegisterMonitorRequest {
        method = method == null ? CheckMethod.GET : method;
        expectedStatus = expectedStatus == null ? 200 : expectedStatus;
        intervalSeconds = intervalSeconds == null ? 60 : intervalSeconds;
        timeoutMs = timeoutMs == null ? 5_000 : timeoutMs;
    }
}
