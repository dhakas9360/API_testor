package com.pulsewatch.incident;

/** Published inside the transaction that resolves the incident. */
public record IncidentResolved(IncidentResponse incident) {
}
