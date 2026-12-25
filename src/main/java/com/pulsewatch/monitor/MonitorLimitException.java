package com.pulsewatch.monitor;

import com.pulsewatch.login.Plan;

public class MonitorLimitException extends RuntimeException {

    private MonitorLimitException(String message) {
        super(message);
    }

    static MonitorLimitException whenAdding(Plan plan, long current) {
        long tooMany = current - plan.monitorLimit() + 1;
        return new MonitorLimitException("The %s plan includes %d APIs. Delete %s to add another."
                .formatted(plan.label(), plan.monitorLimit(), tooMany == 1 ? "one" : tooMany));
    }

    static MonitorLimitException whenResuming(Plan plan) {
        return new MonitorLimitException("The %s plan checks %d APIs. Pause or delete another one to resume this one."
                .formatted(plan.label(), plan.monitorLimit()));
    }
}
