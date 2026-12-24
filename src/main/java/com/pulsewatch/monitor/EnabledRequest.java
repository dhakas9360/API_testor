package com.pulsewatch.monitor;

import jakarta.validation.constraints.NotNull;

record EnabledRequest(@NotNull Boolean enabled) {
}
