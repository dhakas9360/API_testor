package com.pulsewatch.common;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Background jobs. Tests switch them off and trigger the work themselves. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "pulsewatch.scheduling.enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {
}
