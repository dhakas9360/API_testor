package com.pulsewatch.payment;

import com.pulsewatch.login.Accounts;
import com.pulsewatch.login.Plan;
import com.pulsewatch.monitor.MonitorService;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes the plan and the monitors together. Each method locks the account first and reads committed data, so a monitor
 * that is added or resumed at the same moment is counted.
 */
@Service
class PlanChanges {

    /** Razorpay tries a failed charge again on the next three days, so this leaves time for all of them. */
    static final Duration GRACE = Duration.ofDays(5);

    private static final Logger log = LoggerFactory.getLogger(PlanChanges.class);

    private final Accounts accounts;
    private final MonitorService monitors;

    PlanChanges(Accounts accounts, MonitorService monitors) {
        this.accounts = accounts;
        this.monitors = monitors;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    void paid(String subscriptionId) {
        accounts.startPro(subscriptionId).ifPresent(accountId -> {
            monitors.fitTo(Plan.PRO, accountId);
            log.info("Subscription {} is paid, so its account is on Pro now", subscriptionId);
        });
    }

    /** The first call starts the grace period, and a call after its end moves the account to Free. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    void notPaid(String subscriptionId) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        if (accounts.letProEndAt(subscriptionId, now.plus(GRACE))) {
            log.info("Payments for subscription {} have stopped, so Pro ends in {} days", subscriptionId, GRACE.toDays());
            return;
        }
        accounts.endProIfDue(subscriptionId, now).ifPresent(accountId -> {
            monitors.fitTo(Plan.FREE, accountId);
            log.info("Subscription {} is still not paid, so its account is on Free now", subscriptionId);
        });
    }
}
