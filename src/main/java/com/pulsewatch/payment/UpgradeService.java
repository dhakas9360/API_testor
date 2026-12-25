package com.pulsewatch.payment;

import com.pulsewatch.login.Accounts;
import com.pulsewatch.login.Accounts.Customer;
import com.pulsewatch.login.Plan;
import com.pulsewatch.payment.Razorpay.Subscription;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Starts the payment for Pro. The customer pays Razorpay, so card and UPI details never reach this server. */
@Service
class UpgradeService {

    /** @param amount in the currency's smallest unit */
    record Price(long amount, String currency, String period, int interval) {
    }

    /**
     * What the browser needs to open Razorpay's payment window.
     *
     * @param repair true to pay a failed charge of a running subscription, false to pay for the first time
     */
    record Checkout(String keyId, String subscriptionId, String email, boolean repair) {
    }

    private static final int MAX_YEARS = 10; // the longest that Razorpay's guide allows

    private final PaymentProperties properties;
    private final Razorpay razorpay;
    private final Accounts accounts;
    private final SubscriptionSync sync;
    private volatile Price price; // kept, because a plan at Razorpay can't be changed

    UpgradeService(PaymentProperties properties, Razorpay razorpay, Accounts accounts, SubscriptionSync sync) {
        this.properties = properties;
        this.razorpay = razorpay;
        this.accounts = accounts;
        this.sync = sync;
    }

    /** Empty when this account can't upgrade. */
    Optional<Price> offerFor(Long accountId) {
        return properties.isEnabled() && accounts.planOf(accountId) == Plan.FREE ? Optional.of(price()) : Optional.empty();
    }

    /**
     * Uses the account's latest subscription again unless it has ended, however often the customer clicks or reloads the
     * page, so that nobody ends up paying for two.
     */
    Checkout start(Long accountId) {
        Customer customer = accounts.customer(accountId);
        boolean canPay = customer.plan() == Plan.FREE || customer.proEndsAt() != null;
        if (!properties.isEnabled() || !canPay) {
            throw new PaymentException(HttpStatus.CONFLICT, "This account can't be upgraded.");
        }
        Optional<Subscription> latest = Optional.ofNullable(customer.subscriptionId()).flatMap(razorpay::find);
        if (latest.isPresent()) {
            Subscription subscription = latest.get();
            if (subscription.hasFailedPayment()) {
                return checkout(customer, subscription.id(), true);
            }
            if (subscription.isWaitingForFirstPayment() && subscription.planId().equals(properties.planId())) {
                return checkout(customer, subscription.id(), false);
            }
            if (!subscription.isWaitingForFirstPayment() && !subscription.hasEnded()) {
                throw new PaymentException(HttpStatus.CONFLICT, sync.apply(subscription)
                        ? "Your payment is confirmed. You have Pro now."
                        : "Razorpay already has your payment. Pro starts as soon as it is confirmed.");
            }
        }
        String created = razorpay.subscribe(properties.planId(), numberOfPayments(price()), accountId).id();
        if (accounts.replaceSubscription(accountId, customer.subscriptionId(), created)) {
            return checkout(customer, created, false);
        }
        // A second click was faster. Its subscription counts, and this one is never shown to anyone.
        return checkout(customer, accounts.customer(accountId).subscriptionId(), false);
    }

    /**
     * Asks Razorpay about this account's own subscription, so that Pro can start before the webhook arrives, or without it.
     * Returns true when it is paid.
     */
    boolean confirm(Long accountId) {
        return properties.isEnabled() && Optional.ofNullable(accounts.customer(accountId).subscriptionId())
                .flatMap(razorpay::find)
                .map(sync::apply)
                .orElse(false);
    }

    private Checkout checkout(Customer customer, String subscriptionId, boolean repair) {
        return new Checkout(properties.keyId(), subscriptionId, customer.email(), repair);
    }

    private Price price() {
        if (price == null) {
            Razorpay.Plan plan = razorpay.plan(properties.planId());
            price = new Price(plan.item().amount(), plan.item().currency(), plan.period(), plan.interval());
        }
        return price;
    }

    private static int numberOfPayments(Price price) {
        int perYear = switch (price.period()) {
            case "monthly" -> 12;
            case "yearly" -> 1;
            default -> throw new IllegalStateException("The plan at Razorpay must be monthly or yearly");
        };
        return Math.max(1, MAX_YEARS * perYear / price.interval());
    }
}
