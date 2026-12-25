package com.pulsewatch.login;

import static org.assertj.core.api.Assertions.assertThat;

import com.pulsewatch.TestDatabase;
import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Goes through the real login page over HTTP, the way a browser does. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
    "pulsewatch.scheduling.enabled=false", "pulsewatch.login.password=" + LoginTest.PASSWORD})
@ActiveProfiles("h2")
class LoginTest {

    static final String PASSWORD = "only-for-this-test";
    private static final Pattern CSRF_FIELD = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"");
    private static final String NEW_MONITOR = "{\"name\": \"A\", \"url\": \"https://example.com\"}";

    private final CookieManager cookies = new CookieManager();
    private final HttpClient browser = HttpClient.newBuilder().cookieHandler(cookies).build();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clear() {
        TestDatabase.clear(jdbc);
    }

    @Test
    void nothingIsAvailableWithoutLoggingIn() throws Exception {
        assertThat(send(request("/api/v1/monitors")).statusCode()).isEqualTo(401);

        HttpResponse<String> page = send(request("/").header("Accept", "text/html"));
        assertThat(page.statusCode()).isEqualTo(302);
        assertThat(page.headers().firstValue("Location").orElseThrow()).endsWith("/login");
        assertThat(send(request("/dashboard.js").header("Accept", "*/*")).body()).doesNotContain("getJson");
    }

    @Test
    void aWrongPasswordIsRefused() throws Exception {
        assertThat(logIn("wrong-password").headers().firstValue("Location").orElseThrow()).endsWith("/login?error");
        assertThat(send(request("/api/v1/monitors")).statusCode()).isEqualTo(401);
    }

    @Test
    void theDashboardWorksAfterLoggingInAndStopsAfterLoggingOut() throws Exception {
        assertThat(logIn(PASSWORD).headers().firstValue("Location").orElseThrow()).endsWith("/");
        assertThat(send(request("/").header("Accept", "text/html")).body()).contains("Watch an API");
        assertThat(send(request("/api/v1/monitors")).statusCode()).isEqualTo(200);

        assertThat(send(post("/api/v1/monitors").header("X-XSRF-TOKEN", csrfCookie())).statusCode()).isEqualTo(201);

        send(post("/logout").header("X-XSRF-TOKEN", csrfCookie()));
        assertThat(send(request("/api/v1/monitors")).statusCode()).isEqualTo(401);
    }

    @Test
    void anotherWebsiteCannotMakeChangesThroughTheBrowser() throws Exception {
        logIn(PASSWORD);

        assertThat(send(post("/api/v1/monitors")).statusCode()).isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM monitors", Integer.class)).isZero();
    }

    private HttpResponse<String> logIn(String password) throws IOException, InterruptedException {
        Matcher csrf = CSRF_FIELD.matcher(send(request("/login")).body());
        assertThat(csrf.find()).isTrue();
        String form = "username=admin&password=" + password + "&_csrf="
                + URLEncoder.encode(csrf.group(1), StandardCharsets.UTF_8);
        return send(request("/login").header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString(form)));
    }

    private String csrfCookie() {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
                .map(HttpCookie::getValue)
                .findFirst().orElseThrow();
    }

    private HttpRequest.Builder post(String path) {
        return request(path).header("Content-Type", "application/json").POST(BodyPublishers.ofString(NEW_MONITOR));
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return browser.send(request.build(), BodyHandlers.ofString());
    }
}
