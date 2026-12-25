package com.pulsewatch.login;

import static org.assertj.core.api.Assertions.assertThat;

import com.pulsewatch.Browser;
import com.pulsewatch.TestDatabase;
import java.net.http.HttpRequest.BodyPublishers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Customers sign up over HTTP, and each of them only ever reaches their own monitors. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
    "pulsewatch.scheduling.enabled=false", "pulsewatch.login.sign-up=true",
    "pulsewatch.login.password=" + CustomerAccountTest.OPERATOR_PASSWORD})
@ActiveProfiles("h2")
class CustomerAccountTest {

    static final String OPERATOR_PASSWORD = "only-for-this-test";
    private static final String PASSWORD = "a-customers-password";
    private static final String MONITORS = "/api/v1/monitors";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clear() {
        TestDatabase.clear(jdbc);
    }

    @Test
    void aVisitorCanSignUpAndLogIn() throws Exception {
        Browser visitor = new Browser(port);
        assertThat(visitor.get("/login").body()).contains("/signup");

        assertThat(visitor.signUp("Asha@Example.com", PASSWORD)).isEqualTo("/login?registered");
        assertThat(visitor.get("/login?registered").body()).contains("Your account is ready");
        assertThat(visitor.get(MONITORS).statusCode()).as("signing up does not log in").isEqualTo(401);

        assertThat(visitor.logIn("asha@example.com", "not-the-password")).isEqualTo("/login?error");
        assertThat(visitor.logIn("ASHA@example.com", PASSWORD)).isEqualTo("/");
        assertThat(visitor.get(MONITORS).body()).isEqualTo("[]");
    }

    @Test
    void passwordsAreStoredHashed() throws Exception {
        new Browser(port).signUp("asha@example.com", PASSWORD);

        assertThat(jdbc.queryForObject("SELECT password_hash FROM accounts WHERE email = 'asha@example.com'", String.class))
                .startsWith("{bcrypt}").doesNotContain(PASSWORD);
    }

    @Test
    void customersAndTheOperatorOnlySeeTheirOwnMonitorsAndIncidents() throws Exception {
        Browser asha = Browser.customer(port, "asha@example.com");
        Browser ravi = Browser.customer(port, "ravi@example.com");
        Browser operator = new Browser(port);
        operator.logIn("admin", OPERATOR_PASSWORD);
        openIncident(addMonitor(asha, "Asha API"), "asha is down");
        openIncident(addMonitor(ravi, "Ravi API"), "ravi is down");
        openIncident(addMonitor(operator, "Operator API"), "operator is down");

        for (String path : new String[] {MONITORS, "/api/v1/incidents", "/api/v1/incidents?openOnly=true"}) {
            assertThat(asha.get(path).body()).containsIgnoringCase("asha").doesNotContainIgnoringCase("ravi", "operator");
            assertThat(ravi.get(path).body()).containsIgnoringCase("ravi").doesNotContainIgnoringCase("asha", "operator");
            assertThat(operator.get(path).body()).containsIgnoringCase("operator").doesNotContainIgnoringCase("asha", "ravi");
        }
    }

    @Test
    void someoneElsesMonitorLooksLikeItDoesNotExist() throws Exception {
        String monitor = MONITORS + "/" + addMonitor(Browser.customer(port, "asha@example.com"), "Asha API");
        Browser operator = new Browser(port);
        operator.logIn("admin", OPERATOR_PASSWORD);

        for (Browser other : new Browser[] {Browser.customer(port, "ravi@example.com"), operator}) {
            assertThat(other.get(monitor).statusCode()).isEqualTo(404);
            assertThat(other.get(monitor + "/checks").statusCode()).isEqualTo(404);
            assertThat(other.api("PUT", monitor, "{\"name\": \"Taken\", \"url\": \"https://example.org\"}").statusCode())
                    .isEqualTo(404);
            assertThat(other.api("PUT", monitor + "/enabled", "{\"enabled\": false}").statusCode()).isEqualTo(404);
            assertThat(other.api("DELETE", monitor, "").statusCode()).isEqualTo(404);
        }
        assertThat(jdbc.queryForMap("SELECT name, url, enabled FROM monitors"))
                .containsEntry("name", "Asha API").containsEntry("url", "https://example.com").containsEntry("enabled", true);
    }

    @Test
    void anOwnerSentInTheRequestIsIgnored() throws Exception {
        Browser ravi = Browser.customer(port, "ravi@example.com");
        Long operatorId = TestDatabase.operatorId(jdbc);

        ravi.api("POST", MONITORS, "{\"name\": \"A\", \"url\": \"https://example.com\", \"ownerId\": %d}".formatted(operatorId));

        assertThat(jdbc.queryForList("SELECT owner_id FROM monitors", Long.class)).doesNotContain(operatorId);
    }

    @Test
    void anAddressCanOnlyBeUsedOnce() throws Exception {
        Browser visitor = new Browser(port);
        visitor.signUp("asha@example.com", PASSWORD);

        assertThat(visitor.signUp("ASHA@example.com", "another-password")).isEqualTo("/signup?error=taken");
        assertThat(visitor.get("/signup?error=taken").body()).contains("already has an account");
        assertThat(visitor.logIn("asha@example.com", PASSWORD)).as("the first password still works").isEqualTo("/");
    }

    @ParameterizedTest
    @CsvSource({
        "operator, long-enough-password, email",
        "admin, long-enough-password, email",
        "'', long-enough-password, email",
        "asha@example.com, too-short, password",
        "asha@example.com, '            ', password",
        "asha@example.com, 1234567890123456789012345678901234567890123456789012345678901234567890123, password"})
    void refusesInvalidDetails(String email, String password, String error) throws Exception {
        assertThat(new Browser(port).signUp(email, password)).isEqualTo("/signup?error=" + error);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM accounts", Integer.class)).isEqualTo(1);
    }

    @Test
    void signingUpNeedsTheRealForm() throws Exception {
        Browser visitor = new Browser(port);

        visitor.send(visitor.request("/signup").header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString("email=a%40example.com&password=long-enough-password")));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM accounts", Integer.class)).isEqualTo(1);
    }

    @Test
    void thePagesNeverRepeatWhatAVisitorSends() throws Exception {
        Browser visitor = new Browser(port);

        assertThat(visitor.get("/signup?error=%3Cscript%3Ealert(1)%3C/script%3E").body()).doesNotContain("alert(1)");
        assertThat(visitor.get("/login?error=%3Cscript%3Ealert(1)%3C/script%3E").body()).doesNotContain("alert(1)");
    }

    private long addMonitor(Browser owner, String name) throws Exception {
        owner.get(MONITORS);
        assertThat(owner.api("POST", MONITORS, "{\"name\": \"%s\", \"url\": \"https://example.com\"}".formatted(name))
                .statusCode()).isEqualTo(201);
        return jdbc.queryForObject("SELECT id FROM monitors WHERE name = ?", Long.class, name);
    }

    private void openIncident(long monitorId, String reason) {
        jdbc.update("""
                INSERT INTO incidents (monitor_id, open_monitor_id, started_at, detected_at, reason)
                VALUES (?, ?, '2026-01-01', '2026-01-01', ?)""", monitorId, monitorId, reason);
    }
}
