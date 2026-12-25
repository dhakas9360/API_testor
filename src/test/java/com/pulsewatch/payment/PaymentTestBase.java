package com.pulsewatch.payment;

import com.pulsewatch.Browser;
import com.pulsewatch.TestDatabase;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** One customer, and a stand-in for Razorpay that lives as long as the application context the tests share. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
    "pulsewatch.scheduling.enabled=false", "pulsewatch.login.sign-up=true",
    "pulsewatch.login.password=" + PaymentTestBase.OPERATOR_PASSWORD,
    "pulsewatch.payments.key-id=" + FakeRazorpay.KEY_ID, "pulsewatch.payments.key-secret=" + FakeRazorpay.KEY_SECRET,
    "pulsewatch.payments.webhook-secret=" + FakeRazorpay.WEBHOOK_SECRET,
    "pulsewatch.payments.plan-id=" + FakeRazorpay.PLAN_ID})
@ActiveProfiles("h2")
abstract class PaymentTestBase {

    static final String OPERATOR_PASSWORD = "only-for-this-test";
    static final String UPGRADE = "/api/v1/upgrade";
    static final FakeRazorpay razorpay = startRazorpay();

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    Browser asha;

    @DynamicPropertySource
    static void razorpayAddress(DynamicPropertyRegistry registry) {
        registry.add("pulsewatch.payments.api-url", razorpay::url);
    }

    @BeforeEach
    void signUp() throws Exception {
        TestDatabase.clear(jdbc);
        razorpay.reset();
        asha = Browser.customer(port, "asha@example.com");
    }

    static HttpResponse<String> start(Browser browser) throws Exception {
        return browser.api("POST", UPGRADE, "");
    }

    String savedSubscription() {
        return jdbc.queryForObject("SELECT subscription_id FROM accounts WHERE email = 'asha@example.com'", String.class);
    }

    String planOf(String email) {
        return jdbc.queryForObject("SELECT plan FROM accounts WHERE email = ?", String.class, email);
    }

    private static FakeRazorpay startRazorpay() {
        try {
            return new FakeRazorpay(0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
