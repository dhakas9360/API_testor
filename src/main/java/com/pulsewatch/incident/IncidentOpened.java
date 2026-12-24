package com.pulsewatch.incident;

/** Published inside the transaction that opens the incident. */
public record IncidentOpened(IncidentResponse incident) {
}
