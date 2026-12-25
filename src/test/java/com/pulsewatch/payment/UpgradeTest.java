package com.pulsewatch.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.pulsewatch.Browser;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Starting a payment. */
class UpgradeTest extends PaymentTestBase {

    @Test
    void theOfferShowsThePriceFromRazorpay() throws Exception {
        assertThat(asha.get(UPGRADE).body())
                .isEqualTo("{\"amount\":49900,\"currency\":\"INR\",\"period\":\"monthly\",\"interval\":1}");
    }

    @Test
    void startingAPaymentCreatesASubscriptionForThisAccount() throws Exception {
        HttpResponse<String> answer = start(asha);

        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body()).isEqualTo("{\"keyId\":\"rzp_test_fake\","
                + "\"subscriptionId\":\"sub_00000000000001\",\"email\":\"asha@example.com\",\"repair\":false}");
        Long accountId = jdbc.queryForObject("SELECT id FROM accounts WHERE email = 'asha@example.com'", Long.class);
        assertThat(razorpay.created).singleElement().satisfies(body -> assertThat(body)
                .contains("\"plan_id\":\"" + FakeRazorpay.PLAN_ID + "\"", "\"total_count\":120",
                        "\"account_id\":\"" + accountId + "\""));
        assertThat(savedSubscription()).isEqualTo("sub_00000000000001");
    }

    @Test
    void startingAPaymentDoesNotGiveProYet() throws Exception {
        start(asha);

        assertThat(asha.get("/api/v1/plan").body()).contains("\"name\":\"Free\"");
    }

    @Test
    void clickingAgainReusesTheUnpaidSubscription() throws Exception {
        String first = start(asha).body();

        assertThat(start(asha).body()).isEqualTo(first);
        assertThat(razorpay.created).hasSize(1);
    }

    @Test
    void clicksAtTheSameMomentAllGetTheSameSubscription() throws Exception {
        int clicks = 6;
        CyclicBarrier barrier = new CyclicBarrier(clicks);
        ExecutorService pool = Executors.newFixedThreadPool(clicks);
        try {
            Set<String> answers = new HashSet<>();
            Callable<String> click = () -> {
                barrier.await();
                return start(asha).body();
            };
            for (Future<String> answer : pool.invokeAll(Collections.nCopies(clicks, click))) {
                answers.add(answer.get());
            }
            assertThat(answers).singleElement().asString().contains(savedSubscription());
        } finally {
            pool.shutdownNow();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"authenticated", "active", "paused"})
    void nobodyCanPayTwice(String status) throws Exception {
        start(asha);
        razorpay.setStatus(savedSubscription(), status);

        HttpResponse<String> answer = start(asha);

        assertThat(answer.statusCode()).isEqualTo(409);
        assertThat(answer.body()).contains(status.equals("active") ? "You have Pro now" : "already has your payment");
        assertThat(razorpay.created).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancelled", "completed", "expired"})
    void anEndedSubscriptionIsReplaced(String status) throws Exception {
        start(asha);
        razorpay.setStatus(savedSubscription(), status);

        assertThat(start(asha).body()).contains("sub_00000000000002");
        assertThat(savedSubscription()).isEqualTo("sub_00000000000002");
    }

    @Test
    void aSubscriptionWithAnOldPriceOrFromOtherKeysIsReplaced() throws Exception {
        start(asha);
        razorpay.subscriptions.put(savedSubscription(), new String[] {"plan_old", "created"});
        assertThat(start(asha).body()).contains("sub_00000000000002");

        razorpay.subscriptions.clear();
        assertThat(start(asha).body()).contains("sub_00000000000003");
    }

    @Test
    void everyCustomerGetsTheirOwnSubscription() throws Exception {
        start(asha);

        assertThat(start(Browser.customer(port, "ravi@example.com")).body())
                .contains("sub_00000000000002", "ravi@example.com");
    }

    @Test
    void proAccountsAndTheOperatorHaveNothingToUpgradeTo() throws Exception {
        jdbc.update("UPDATE accounts SET plan = 'PRO' WHERE email = 'asha@example.com'");
        Browser operator = new Browser(port);
        operator.logIn("admin", OPERATOR_PASSWORD);
        operator.get("/api/v1/plan");

        for (Browser browser : new Browser[] {asha, operator}) {
            assertThat(browser.get(UPGRADE).statusCode()).isEqualTo(204);
            assertThat(start(browser).statusCode()).isEqualTo(409);
        }
        assertThat(razorpay.created).isEmpty();
    }

    @Test
    void saysThatNothingWasChargedWhenRazorpayIsDown() throws Exception {
        razorpay.down = true;

        HttpResponse<String> answer = start(asha);

        assertThat(answer.statusCode()).isEqualTo(502);
        assertThat(answer.body()).contains("nothing was charged").doesNotContain(FakeRazorpay.KEY_SECRET, razorpay.url());
        assertThat(savedSubscription()).isNull();
    }

    @Test
    void visitorsAndOtherWebsitesCannotStartAPayment() throws Exception {
        assertThat(new Browser(port).get(UPGRADE).statusCode()).isEqualTo(401);
        assertThat(asha.send(asha.request(UPGRADE).POST(BodyPublishers.noBody())).statusCode()).isEqualTo(403);
        assertThat(razorpay.created).isEmpty();
    }
}
