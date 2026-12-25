package com.pulsewatch.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PaymentPropertiesTest {

    private static final URI API = URI.create("https://api.razorpay.com");

    @Test
    void paymentsAreOffWhenNothingIsSet() {
        assertThat(new PaymentProperties("", "", "", "", API).isEnabled()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "'', the-secret, hook-secret, plan_1", "rzp_test_1, '', hook-secret, plan_1", "rzp_test_1, the-secret, '', plan_1",
        "rzp_test_1, the-secret, hook-secret, ''", "rzp_live_1, the-secret, hook-secret, plan_1"})
    void refusesIncompleteSettingsAndLiveKeysWithoutRevealingThem(
            String keyId, String keySecret, String webhookSecret, String planId) {
        assertThatThrownBy(() -> new PaymentProperties(keyId, keySecret, webhookSecret, planId, API))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContainingAny("the-secret", "hook-secret");
    }

    @Test
    void neverPrintsTheSecret() {
        PaymentProperties properties = new PaymentProperties("rzp_test_1", "the-secret", "hook-secret", "plan_1", API);

        assertThat(properties.isEnabled()).isTrue();
        assertThat(properties.toString()).doesNotContain("the-secret", "hook-secret");
    }
}
