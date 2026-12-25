package com.pulsewatch.monitor;

import java.time.Instant;

/**
 * @param monitorLimit null when there is no limit
 * @param proEndsAt    set while payments have stopped, and null otherwise
 */
public record PlanResponse(String name, long monitors, Integer monitorLimit, Instant proEndsAt) {
}
