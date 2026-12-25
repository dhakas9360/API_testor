package com.pulsewatch.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pulsewatch.Browser;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

/** What happens to a Pro account when the payments stop. */
class ProEndTest extends PaymentTestBase {

    private static final String ASHA = "asha@example.com";
    private static final String MONITORS = "/api/v1/monitors";

    @Autowired
    private SubscriptionSync sync;

    private String subscription;

    @BeforeEach
    void ashaPaysAndAddsFiveMonitors() throws Exception {
        start(asha);
        subscription = savedSubscription();
        subscriptionBecomes("active");
        for (int i = 1; i <= 5; i++) {
            assertThat(add("API " + i).statusCode()).isEqualTo(201);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending", "halted", "cancelled", "completed", "paused"})
    void proGoesOnForFiveDays(String status) throws Exception {
        subscriptionBecomes(status);

        assertThat(planOf(ASHA)).isEqualTo("PRO");
        assertThat(running()).hasSize(5);
        assertThat(proEndsAt()).isCloseTo(Instant.now().plus(Duration.ofDays(5)), within(1, ChronoUnit.MINUTES));
    }

    @Test
    void moreFailuresDoNotMoveTheEnd() throws Exception {
        subscriptionBecomes("pending");
        Instant end = proEndsAt();

        subscriptionBecomes("halted");
        subscriptionBecomes("cancelled");

        assertThat(proEndsAt()).isEqualTo(end);
        assertThat(planOf(ASHA)).isEqualTo("PRO");
    }

    @Test
    void aPaymentDuringTheGracePeriodCallsTheEndOff() throws Exception {
        subscriptionBecomes("pending");

        subscriptionBecomes("active");

        assertThat(proEndsAt()).isNull();
        assertThat(planOf(ASHA)).isEqualTo("PRO");
        assertThat(running()).hasSize(5);
    }

    @Test
    void afterTheGracePeriodTheNewestMonitorsArePausedAndNothingIsDeleted() throws Exception {
        jdbc.update("INSERT INTO check_results (monitor_id, checked_at, successful, latency_ms) "
                + "SELECT id, '2026-01-01', TRUE, 1 FROM monitors");

        endPro();

        assertThat(planOf(ASHA)).isEqualTo("FREE");
        assertThat(proEndsAt()).isNull();
        assertThat(running()).containsExactly("API 1", "API 2", "API 3");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM monitors", Integer.class)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM check_results", Integer.class)).isEqualTo(5);
        assertThat(asha.get("/api/v1/plan").body()).contains("\"name\":\"Free\",\"monitors\":5,\"monitorLimit\":3");
    }

    @Test
    void aPaymentMadeJustInTimeCountsEvenIfItsWebhookWasMissed() throws Exception {
        subscriptionBecomes("pending");
        gracePeriodIsOver();
        razorpay.setStatus(subscription, "active");

        sync.updateAllPro();

        assertThat(planOf(ASHA)).isEqualTo("PRO");
        assertThat(proEndsAt()).isNull();
    }

    @Test
    void nobodyLosesProBecauseRazorpayIsDown() throws Exception {
        subscriptionBecomes("pending");
        gracePeriodIsOver();
        razorpay.down = true;

        sync.updateAllPro();

        assertThat(planOf(ASHA)).isEqualTo("PRO");
    }

    @Test
    void theHourlyCheckNoticesAMissedWebhookAndAnUnknownSubscription() throws Exception {
        razorpay.setStatus(subscription, "halted");
        sync.updateAllPro();
        assertThat(proEndsAt()).isNotNull();

        jdbc.update("UPDATE accounts SET pro_ends_at = NULL");
        razorpay.subscriptions.clear();
        sync.updateAllPro();
        assertThat(proEndsAt()).isNotNull();
    }

    @Test
    void onFreeTheCustomerChoosesWhichThreeRun() throws Exception {
        endPro();

        HttpResponse<String> refused = enable("API 5", true);
        assertThat(refused.statusCode()).isEqualTo(403);
        assertThat(refused.body()).contains("Pause or delete another one to resume this one.");
        assertThat(add("API 6").body()).contains("includes 3 APIs. Delete 3 to add another.");

        assertThat(enable("API 1", false).statusCode()).isEqualTo(200);
        assertThat(enable("API 5", true).statusCode()).isEqualTo(200);
        assertThat(running()).containsExactly("API 2", "API 3", "API 5");
    }

    @Test
    void resumingAtTheSameMomentCannotPassTheLimit() throws Exception {
        endPro();
        enable("API 1", false);
        enable("API 2", false);
        CyclicBarrier barrier = new CyclicBarrier(4);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Integer>> clicks = Stream.of("API 1", "API 2", "API 4", "API 5")
                    .<Callable<Integer>>map(name -> () -> {
                        barrier.await();
                        return enable(name, true).statusCode();
                    }).toList();
            for (Future<Integer> answer : pool.invokeAll(clicks)) {
                assertThat(answer.get()).isIn(200, 403);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(running()).hasSize(3);
    }

    @Test
    void payingAgainResumesOnlyWhatTheEndOfProPaused() throws Exception {
        enable("API 2", false); // the customer's own choice, which must stay
        endPro();
        assertThat(running()).containsExactly("API 1", "API 3", "API 4");

        subscriptionBecomes("active");

        assertThat(planOf(ASHA)).isEqualTo("PRO");
        assertThat(running()).containsExactly("API 1", "API 3", "API 4", "API 5");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aFailedChargeIsPaidOnTheSameSubscription(boolean alreadyOnFree) throws Exception {
        subscriptionBecomes("halted");
        if (alreadyOnFree) {
            gracePeriodIsOver();
            sync.updateAllPro();
        }

        HttpResponse<String> answer = start(asha);

        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body()).contains(subscription, "\"repair\":true");
        assertThat(razorpay.created).hasSize(1);
    }

    @Test
    void aCancelledSubscriptionCanBeReplacedDuringTheGracePeriod() throws Exception {
        subscriptionBecomes("cancelled");

        assertThat(start(asha).body()).contains("sub_00000000000002", "\"repair\":false");
        sync.updateAllPro();
        assertThat(planOf(ASHA)).isEqualTo("PRO");

        razorpay.setStatus("sub_00000000000002", "active");
        assertThat(asha.api("POST", UPGRADE + "/confirm", "").body()).isEqualTo("{\"paid\":true}");
        assertThat(proEndsAt()).isNull();
    }

    @Test
    void anAccountThatPaysCannotStartAnotherPayment() throws Exception {
        assertThat(start(asha).statusCode()).isEqualTo(409);
        assertThat(razorpay.created).hasSize(1);
    }

    @Test
    void otherAccountsAreNotAffected() throws Exception {
        Browser ravi = Browser.customer(port, "ravi@example.com");
        String second = start(ravi).body().replaceAll(".*(sub_\\d+).*", "$1");
        razorpay.setStatus(second, "active");
        ravi.api("POST", UPGRADE + "/confirm", "");
        jdbc.update("UPDATE accounts SET plan = 'PRO' WHERE email = 'operator'"); // Pro without a subscription

        endPro();

        assertThat(planOf("ravi@example.com")).isEqualTo("PRO");
        assertThat(planOf("operator")).isEqualTo("PRO");
        jdbc.update("UPDATE accounts SET plan = 'UNLIMITED' WHERE email = 'operator'");
    }

    /** Changes the state at Razorpay and lets the server hear of it. */
    private void subscriptionBecomes(String status) {
        razorpay.setStatus(subscription, status);
        sync.update(subscription);
    }

    private void endPro() {
        subscriptionBecomes("halted");
        gracePeriodIsOver();
        sync.updateAllPro();
    }

    private void gracePeriodIsOver() {
        jdbc.update("UPDATE accounts SET pro_ends_at = '2026-01-01' WHERE pro_ends_at IS NOT NULL");
    }

    /** As the customer sees it, or null. */
    private Instant proEndsAt() throws Exception {
        Matcher end = Pattern.compile("\"proEndsAt\":\"([^\"]+)\"").matcher(asha.get("/api/v1/plan").body());
        return end.find() ? Instant.parse(end.group(1)) : null;
    }

    private List<String> running() {
        return jdbc.queryForList("SELECT name FROM monitors WHERE enabled = TRUE ORDER BY id", String.class);
    }

    private HttpResponse<String> add(String name) throws Exception {
        return asha.api("POST", MONITORS, "{\"name\": \"" + name + "\", \"url\": \"https://example.com\"}");
    }

    private HttpResponse<String> enable(String name, boolean enabled) throws Exception {
        Long id = jdbc.queryForObject("SELECT id FROM monitors WHERE name = ?", Long.class, name);
        return asha.api("PUT", MONITORS + "/" + id + "/enabled", "{\"enabled\": " + enabled + "}");
    }
}
