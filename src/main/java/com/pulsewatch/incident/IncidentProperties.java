package com.pulsewatch.incident;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** @param failureThreshold failed checks in a row that open an incident */
@Validated
@ConfigurationProperties("pulsewatch.incidents")
record IncidentProperties(@DefaultValue("3") @Min(1) int failureThreshold) {
}
