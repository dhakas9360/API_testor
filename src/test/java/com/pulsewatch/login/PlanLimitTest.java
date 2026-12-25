package com.pulsewatch.login;

import static org.assertj.core.api.Assertions.assertThat;

import com.pulsewatch.Browser;
import com.pulsewatch.TestDatabase;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** The server refuses more monitors than the plan includes. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
    "pulsewatch.scheduling.enabled=false", "pulsewatch.login.sign-up=true",
    "pulsewatch.login.password=" + CustomerAccountTest.OPERATOR_PASSWORD})
@ActiveProfiles("h2")
class PlanLimitTest {

    private static final String MONITORS = "/api/v1/monitors";
    private static final String PLAN = "/api/v1/plan";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clear() {
        TestDatabase.clear(jdbc);
    }

    @Test
    void newAccountsGetThreeMonitors() throws Exception {
        Browser asha = Browser.customer(port, "asha@example.com");
        assertThat(asha.get(PLAN).body()).isEqualTo("{\"name\":\"Free\",\"monitors\":0,\"monitorLimit\":3,\"proEndsAt\":null}");

        assertThat(add(asha, 3)).containsOnly(201);

        HttpResponse<String> refused = addOne(asha);
        assertThat(refused.statusCode()).isEqualTo(403);
        assertThat(refused.body()).contains("The Free plan includes 3 APIs. Delete one to add another.");
        assertThat(asha.get(PLAN).body()).contains("\"monitors\":3");
        assertThat(count()).isEqualTo(3);

        assertThat(add(Browser.customer(port, "ravi@example.com"), 1)).as("the limit is per account").containsOnly(201);
    }

    @Test
    void pausingDoesNotMakeRoomButDeletingDoes() throws Exception {
        Browser asha = Browser.customer(port, "asha@example.com");
        add(asha, 3);
        String monitor = MONITORS + "/" + jdbc.queryForObject("SELECT MIN(id) FROM monitors", Long.class);

        assertThat(asha.api("PUT", monitor + "/enabled", "{\"enabled\": false}").statusCode()).isEqualTo(200);
        assertThat(addOne(asha).statusCode()).isEqualTo(403);

        assertThat(asha.api("DELETE", monitor, "").statusCode()).isEqualTo(204);
        assertThat(addOne(asha).statusCode()).isEqualTo(201);
    }

    @Test
    void aFullPlanCanStillBeEdited() throws Exception {
        Browser asha = Browser.customer(port, "asha@example.com");
        add(asha, 3);
        Long id = jdbc.queryForObject("SELECT MIN(id) FROM monitors", Long.class);

        assertThat(asha.api("PUT", MONITORS + "/" + id, "{\"name\": \"New name\", \"url\": \"https://example.com\"}")
                .statusCode()).isEqualTo(200);
    }

    @Test
    void proGetsTwentyFiveMonitorsWithoutLoggingInAgain() throws Exception {
        Browser asha = Browser.customer(port, "asha@example.com");
        jdbc.update("UPDATE accounts SET plan = 'PRO' WHERE email = 'asha@example.com'");

        assertThat(add(asha, 25)).containsOnly(201);
        assertThat(addOne(asha).body()).contains("The Pro plan includes 25 APIs");
        assertThat(count()).isEqualTo(25);
    }

    @Test
    void theOperatorHasNoLimit() throws Exception {
        Browser operator = new Browser(port);
        operator.logIn("admin", CustomerAccountTest.OPERATOR_PASSWORD);
        assertThat(operator.get(PLAN).body()).contains("\"monitorLimit\":null");

        assertThat(add(operator, 26)).containsOnly(201);
    }

    @Test
    void nothingIsOfferedWhilePaymentsAreOff() throws Exception {
        Browser asha = Browser.customer(port, "asha@example.com");

        assertThat(asha.get("/api/v1/upgrade").statusCode()).isEqualTo(204);
        assertThat(asha.api("POST", "/api/v1/upgrade", "").statusCode()).isEqualTo(409);
        assertThat(asha.api("POST", "/webhooks/payments", "{}").statusCode()).isEqualTo(404);
    }

    @Test
    void aPlanSentByTheCustomerIsIgnored() throws Exception {
        Browser asha = Browser.customer(port, "asha@example.com");
        HttpResponse<String> signUp = asha.send(asha.request("/signup")
                .header("Content-Type", "application/x-www-form-urlencoded").header("X-XSRF-TOKEN", asha.csrfCookie())
                .POST(BodyPublishers.ofString("email=ravi%40example.com&password=a-customers-password&plan=PRO")));
        assertThat(Browser.location(signUp)).isEqualTo("/login?registered");
        asha.api("PUT", PLAN, "{\"name\": \"Pro\"}");
        asha.api("POST", PLAN, "{\"plan\": \"PRO\"}");

        assertThat(jdbc.queryForList("SELECT plan FROM accounts WHERE email <> 'operator'", String.class))
                .containsExactly("FREE", "FREE");
    }

    @Test
    void requestsSentAtTheSameMomentCannotPassTheLimit() throws Exception {
        Browser asha = Browser.customer(port, "asha@example.com");
        int requests = 8;
        CyclicBarrier start = new CyclicBarrier(requests);
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Future<Integer>> answers = pool.invokeAll(Collections.nCopies(requests, () -> {
                start.await();
                return addOne(asha).statusCode();
            }));
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> answer : answers) {
                statuses.add(answer.get());
            }
            assertThat(statuses).containsOnly(201, 403);
            assertThat(Collections.frequency(statuses, 201)).isEqualTo(3);
            assertThat(count()).isEqualTo(3);
        } finally {
            pool.shutdownNow();
        }
    }

    private List<Integer> add(Browser owner, int monitors) throws Exception {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < monitors; i++) {
            statuses.add(addOne(owner).statusCode());
        }
        return statuses;
    }

    private HttpResponse<String> addOne(Browser owner) throws Exception {
        return owner.api("POST", MONITORS, "{\"name\": \"A\", \"url\": \"https://example.com\"}");
    }

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM monitors", Integer.class);
    }
}
