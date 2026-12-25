package com.pulsewatch.payment;

import com.pulsewatch.login.Accounts;
import com.pulsewatch.payment.Razorpay.Subscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Makes an account's plan match its subscription at Razorpay. Doing it again changes nothing. */
@Component
class SubscriptionSync {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionSync.class);

    private final PaymentProperties properties;
    private final Razorpay razorpay;
    private final Accounts accounts;
    private final PlanChanges plans;

    SubscriptionSync(PaymentProperties properties, Razorpay razorpay, Accounts accounts, PlanChanges plans) {
        this.properties = properties;
        this.razorpay = razorpay;
        this.accounts = accounts;
        this.plans = plans;
    }

    /** Ends grace periods, and notices what a webhook did not tell, for example because this server was asleep. */
    @Scheduled(initialDelay = 60_000, fixedDelay = 3_600_000)
    void updateAllPro() {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            accounts.proSubscriptions().forEach(this::update);
        } catch (PaymentException e) {
            log.warn("Razorpay isn't answering, so nobody's plan is changed. Trying again in an hour");
        }
    }

    void update(String subscriptionId) {
        razorpay.find(subscriptionId).ifPresentOrElse(this::apply, () -> {
            log.warn("Razorpay does not know subscription {}", subscriptionId);
            plans.notPaid(subscriptionId);
        });
    }

    /** Returns true when the subscription is paid, whether or not that was known already. */
    boolean apply(Subscription subscription) {
        if (!subscription.isPaid()) {
            plans.notPaid(subscription.id()); // changes nothing for an account that isn't on Pro
            return false;
        }
        plans.paid(subscription.id());
        if (!accounts.hasSubscription(subscription.id())) {
            log.warn("Subscription {} is paid but belongs to no account here. Check it in the Razorpay dashboard",
                    subscription.id());
        }
        return true;
    }
}
