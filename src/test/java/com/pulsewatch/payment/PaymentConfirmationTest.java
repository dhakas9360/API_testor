package com.pulsewatch.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.pulsewatch.Browser;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Only Razorpay's own answer moves an account to Pro. */
class PaymentConfirmationTest extends PaymentTestBase {

    private static final String ASHA = "asha@example.com";

    /** Razorpay's server: no cookies, no login. */
    private Browser sender;
    private String subscription;

    @BeforeEach
    void startPayment() throws Exception {
        start(asha);
        subscription = savedSubscription();
        sender = new Browser(port);
    }

    @Test
    void aPaidSubscriptionStartsPro() throws Exception {
        razorpay.setStatus(subscription, "active");

        assertThat(deliver(event("subscription.activated", subscription))).isEqualTo(200);

        assertThat(asha.get("/api/v1/plan").body()).contains("\"name\":\"Pro\"", "\"monitorLimit\":25");
        assertThat(asha.get(UPGRADE).statusCode()).as("nothing left to buy").isEqualTo(204);
    }

    @Test
    void repeatedWebhooksChangeNothing() throws Exception {
        razorpay.setStatus(subscription, "active");
        String event = event("subscription.activated", subscription);

        for (int delivery = 0; delivery < 3; delivery++) {
            assertThat(deliver(event)).isEqualTo(200);
        }

        assertThat(planOf(ASHA)).isEqualTo("PRO");
    }

    @Test
    void anOldWebhookDoesNotCountWhenTheSubscriptionHasEnded() throws Exception {
        razorpay.setStatus(subscription, "cancelled");

        assertThat(deliver(event("subscription.activated", subscription))).isEqualTo(200);

        assertThat(planOf(ASHA)).isEqualTo("FREE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"created", "authenticated", "pending", "halted", "paused", "expired"})
    void anUnpaidSubscriptionDoesNotStartPro(String status) throws Exception {
        razorpay.setStatus(subscription, status);

        assertThat(deliver(event("subscription.activated", subscription))).isEqualTo(200);
        assertThat(asha.api("POST", UPGRADE + "/confirm", "").body()).isEqualTo("{\"paid\":false}");

        assertThat(planOf(ASHA)).isEqualTo("FREE");
    }

    @Test
    void forgedWebhooksAreRefused() throws Exception {
        razorpay.setStatus(subscription, "active");
        String event = event("subscription.activated", subscription);

        assertThat(deliver(event, null)).isEqualTo(400);
        assertThat(deliver(event, "")).isEqualTo(400);
        assertThat(deliver(event, sign(event, "another-secret"))).isEqualTo(400);
        assertThat(deliver(event, sign(event, FakeRazorpay.KEY_SECRET))).isEqualTo(400);
        assertThat(deliver(event + " ", sign(event, FakeRazorpay.WEBHOOK_SECRET))).as("changed on the way").isEqualTo(400);

        assertThat(planOf(ASHA)).isEqualTo("FREE");
    }

    @Test
    void onlyThePayingAccountGetsPro() throws Exception {
        start(Browser.customer(port, "ravi@example.com"));
        razorpay.setStatus(subscription, "active");

        deliver(event("subscription.activated", subscription));

        assertThat(planOf(ASHA)).isEqualTo("PRO");
        assertThat(planOf("ravi@example.com")).isEqualTo("FREE");
        assertThat(planOf("operator")).isEqualTo("UNLIMITED");
    }

    @Test
    void webhooksAboutOtherThingsAreAcceptedAndIgnored() throws Exception {
        razorpay.subscriptions.put("sub_of_another_app", new String[] {"plan_other", "active"});

        for (String event : List.of(event("subscription.activated", "sub_of_another_app"),
                event("subscription.activated", "sub_unknown"), "{\"event\":\"payment.captured\",\"payload\":{}}",
                "{\"payload\":{\"subscription\":{\"entity\":{\"id\":7}}}}", "[]", "not json", "")) {
            assertThat(deliver(event)).as(event).isEqualTo(200);
        }

        assertThat(planOf(ASHA)).isEqualTo("FREE");
    }

    @Test
    void razorpayTriesAgainWhenItsStateCouldNotBeRead() throws Exception {
        razorpay.setStatus(subscription, "active");
        razorpay.down = true;
        assertThat(deliver(event("subscription.activated", subscription))).isEqualTo(502);
        assertThat(planOf(ASHA)).isEqualTo("FREE");

        razorpay.down = false;
        assertThat(deliver(event("subscription.activated", subscription))).isEqualTo(200);
        assertThat(planOf(ASHA)).isEqualTo("PRO");
    }

    @Test
    void anOversizedWebhookIsRefused() throws Exception {
        assertThat(deliver(" ".repeat(256 * 1024 + 1))).isEqualTo(413);
    }

    @Test
    void thePageCanAskForTheConfirmationRightAfterPaying() throws Exception {
        razorpay.setStatus(subscription, "active");

        assertThat(asha.api("POST", UPGRADE + "/confirm", "").body()).isEqualTo("{\"paid\":true}");

        assertThat(planOf(ASHA)).isEqualTo("PRO");
    }

    @Test
    void askingDoesNotHelpSomeoneWhoHasNotPaid() throws Exception {
        razorpay.setStatus(subscription, "active");
        Browser ravi = Browser.customer(port, "ravi@example.com");

        assertThat(ravi.api("POST", UPGRADE + "/confirm", "{\"subscriptionId\":\"" + subscription + "\"}").body())
                .isEqualTo("{\"paid\":false}");
        assertThat(sender.send(sender.request(UPGRADE + "/confirm").POST(BodyPublishers.noBody())).statusCode())
                .isIn(401, 403);

        assertThat(planOf("ravi@example.com")).isEqualTo("FREE");
    }

    private int deliver(String event) throws Exception {
        return deliver(event, sign(event, FakeRazorpay.WEBHOOK_SECRET));
    }

    private int deliver(String event, String signature) throws Exception {
        HttpRequest.Builder request = sender.request("/webhooks/payments")
                .header("Content-Type", "application/json").POST(BodyPublishers.ofString(event));
        if (signature != null) {
            request.header("X-Razorpay-Signature", signature);
        }
        return sender.send(request).statusCode();
    }

    private static String sign(String event, String secret) {
        return WebhookSignature.of(event.getBytes(StandardCharsets.UTF_8), secret);
    }

    /** The status inside the message is always "active", to show that it is not what counts. */
    private static String event(String name, String subscriptionId) {
        return """
                {"entity":"event","event":"%s","contains":["subscription"],
                 "payload":{"subscription":{"entity":{"id":"%s","status":"active","paid_count":1}}}}"""
                .formatted(name, subscriptionId);
    }
}
