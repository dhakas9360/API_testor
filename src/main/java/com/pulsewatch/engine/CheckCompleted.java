package com.pulsewatch.engine;

/** Published after a check is stored, inside the same transaction. */
public record CheckCompleted(Long monitorId, CheckResultResponse result) {
}
