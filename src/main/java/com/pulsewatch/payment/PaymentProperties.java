package com.pulsewatch.payment;

import java.net.URI;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Leaving the first four empty turns payments off.
 *
 * @param keyId         public half of the Razorpay API key
 * @param keySecret     secret half, which must never reach a browser or a log
 * @param webhookSecret signs the messages that Razorpay sends to this server; chosen by you, not the same as keySecret
 * @param planId        the plan created at Razorpay, which decides the price of Pro
 */
@ConfigurationProperties("pulsewatch.payments")
record PaymentProperties(
        @DefaultValue("") String keyId,
        @DefaultValue("") String keySecret,
        @DefaultValue("") String webhookSecret,
        @DefaultValue("") String planId,
        @DefaultValue("https://api.razorpay.com") URI apiUrl) {

    // The messages leave out the values, because Spring Boot prints them in the log.
    PaymentProperties {
        long missing = Stream.of(keyId, keySecret, webhookSecret, planId).filter(String::isBlank).count();
        if (missing != 0 && missing != 4) {
            throw new IllegalArgumentException(
                    "Set all of RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET, RAZORPAY_WEBHOOK_SECRET and RAZORPAY_PLAN_ID, "
                            + "or none of them");
        }
        if (missing == 0 && !keyId.startsWith("rzp_test_")) {
            throw new IllegalArgumentException(
                    "Use Razorpay's test keys: customers can't cancel by themselves yet, so real money can't be taken");
        }
    }

    boolean isEnabled() {
        return !keyId.isBlank();
    }

    @Override
    public String toString() {
        return "PaymentProperties[keyId=" + keyId + ", planId=" + planId + "]";
    }
}
