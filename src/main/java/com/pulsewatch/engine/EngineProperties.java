package com.pulsewatch.engine;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** @param workers how many checks may run at the same time */
@Validated
@ConfigurationProperties("pulsewatch.engine")
record EngineProperties(@DefaultValue("10") @Min(1) int workers) {
}
