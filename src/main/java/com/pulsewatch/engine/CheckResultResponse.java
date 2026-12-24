package com.pulsewatch.engine;

import java.time.Instant;

public record CheckResultResponse(
        Long id, Instant checkedAt, boolean successful, Integer statusCode, long latencyMs, String error) {

    static CheckResultResponse from(CheckResult result) {
        return new CheckResultResponse(result.getId(), result.getCheckedAt(), result.isSuccessful(),
                result.getStatusCode(), result.getLatencyMs(), result.getError());
    }
}
