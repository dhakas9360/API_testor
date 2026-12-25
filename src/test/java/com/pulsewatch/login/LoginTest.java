package com.pulsewatch.login;

import static org.assertj.core.api.Assertions.assertThat;

import com.pulsewatch.Browser;
import com.pulsewatch.TestDatabase;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** The operator's login, with sign-up left off as it is by default. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
    "pulsewatch.scheduling.enabled=false", "pulsewatch.login.password=" + LoginTest.PASSWORD})
@ActiveProfiles("h2")
class LoginTest {

    static final String PASSWORD = "only-for-this-test";
    private static final String NEW_MONITOR = "{\"name\": \"A\", \"url\": \"https://example.com\"}";

    private Browser browser;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void start() {
        TestDatabase.clear(jdbc);
        browser = new Browser(port);
    }

    @Test
    void nothingIsAvailableWithoutLoggingIn() throws Exception {
        assertThat(browser.get("/api/v1/monitors").statusCode()).isEqualTo(401);

        HttpResponse<String> page = browser.get("/");
        assertThat(page.statusCode()).isEqualTo(302);
        assertThat(Browser.location(page)).isEqualTo("/login");
        assertThat(browser.send(browser.request("/dashboard.js").header("Accept", "*/*")).body()).doesNotContain("getJson");
    }

    @Test
    void aWrongPasswordIsRefused() throws Exception {
        assertThat(browser.logIn("admin", "wrong-password")).isEqualTo("/login?error");
        assertThat(browser.get("/login?error").body()).contains("not right");
        assertThat(browser.get("/api/v1/monitors").statusCode()).isEqualTo(401);
    }

    @Test
    void theDashboardWorksAfterLoggingInAndStopsAfterLoggingOut() throws Exception {
        assertThat(browser.logIn("admin", PASSWORD)).isEqualTo("/");
        assertThat(browser.get("/").body()).contains("Watch an API");
        assertThat(browser.get("/api/v1/monitors").statusCode()).isEqualTo(200);

        assertThat(browser.api("POST", "/api/v1/monitors", NEW_MONITOR).statusCode()).isEqualTo(201);

        browser.api("POST", "/logout", "");
        assertThat(browser.get("/api/v1/monitors").statusCode()).isEqualTo(401);
    }

    @Test
    void anotherWebsiteCannotMakeChangesThroughTheBrowser() throws Exception {
        browser.logIn("admin", PASSWORD);

        assertThat(browser.send(browser.request("/api/v1/monitors").header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(NEW_MONITOR))).statusCode()).isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM monitors", Integer.class)).isZero();
    }

    @Test
    void theOperatorsDatabaseNameIsNotALogin() throws Exception {
        assertThat(browser.logIn("operator", PASSWORD)).isEqualTo("/login?error");
        assertThat(browser.logIn("operator", "")).isEqualTo("/login?error");
    }

    @Test
    void nobodyCanSignUpUnlessItIsTurnedOn() throws Exception {
        assertThat(browser.get("/login").body()).doesNotContain("/signup");
        assertThat(Browser.location(browser.get("/signup"))).isEqualTo("/login");

        browser.get("/login"); // sets the CSRF cookie, so only the setting is left to refuse the request
        browser.send(browser.request("/signup").header("Content-Type", "application/x-www-form-urlencoded")
                .header("X-XSRF-TOKEN", browser.csrfCookie())
                .POST(BodyPublishers.ofString("email=a%40example.com&password=long-enough-password")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM accounts", Integer.class)).isEqualTo(1);
    }
}
