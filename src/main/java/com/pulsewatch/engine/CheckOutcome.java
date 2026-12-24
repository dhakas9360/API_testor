package com.pulsewatch.engine;

import java.time.Instant;

/** The result of one check. {@code error} is null when it succeeded; {@code statusCode} is null without a response. */
record CheckOutcome(Instant checkedAt, Integer statusCode, long latencyMs, String error) {

    boolean successful() {
        return error == null;
    }
}
