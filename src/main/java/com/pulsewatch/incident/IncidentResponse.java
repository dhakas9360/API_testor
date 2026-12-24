package com.pulsewatch.incident;

import java.time.Instant;

/** {@code resolvedAt} is null while the incident is open. */
public record IncidentResponse(
        Long id, Long monitorId, Instant startedAt, Instant detectedAt, Instant resolvedAt, String reason) {

    static IncidentResponse from(Incident incident) {
        return new IncidentResponse(incident.getId(), incident.getMonitorId(), incident.getStartedAt(),
                incident.getDetectedAt(), incident.getResolvedAt(), incident.getReason());
    }
}
