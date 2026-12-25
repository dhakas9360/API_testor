package com.pulsewatch;

import static org.assertj.core.api.Assertions.assertThat;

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

/** One visitor with their own cookies, who fills in the real pages over HTTP. */
public class Browser {

    private static final Pattern CSRF_FIELD = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"");

    private final CookieManager cookies = new CookieManager();
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();
    private final int port;

    public Browser(int port) {
        this.port = port;
    }

    /** A new customer who has signed up and logged in. */
    public static Browser customer(int port, String email) throws IOException, InterruptedException {
        Browser browser = new Browser(port);
        browser.signUp(email, "a-customers-password");
        assertThat(browser.logIn(email, "a-customers-password")).isEqualTo("/");
        browser.get("/api/v1/monitors"); // sets the CSRF cookie
        return browser;
    }

    /** Returns the address the visitor is sent to. */
    public String logIn(String username, String password) throws IOException, InterruptedException {
        return submit("/login", "username", username, password);
    }

    /** Returns the address the visitor is sent to. */
    public String signUp(String email, String password) throws IOException, InterruptedException {
        return submit("/signup", "email", email, password);
    }

    private String submit(String page, String nameField, String name, String password)
            throws IOException, InterruptedException {
        Matcher csrf = CSRF_FIELD.matcher(send(request(page)).body());
        assertThat(csrf.find()).isTrue();
        String form = nameField + "=" + encode(name) + "&password=" + encode(password) + "&_csrf=" + encode(csrf.group(1));
        return location(send(request(page).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString(form))));
    }

    public HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return send(request(path).header("Accept", path.startsWith("/api") ? "application/json" : "text/html"));
    }

    /** Sends JSON the way the dashboard does. */
    public HttpResponse<String> api(String method, String path, String body) throws IOException, InterruptedException {
        return send(request(path).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrfCookie())
                .method(method, BodyPublishers.ofString(body)));
    }

    public HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return client.send(request.build(), BodyHandlers.ofString());
    }

    public HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    public static String location(HttpResponse<String> response) {
        return URI.create(response.headers().firstValue("Location").orElseThrow()).toString()
                .replaceFirst("^http://[^/]+", "");
    }

    public String csrfCookie() {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
                .map(HttpCookie::getValue)
                .findFirst().orElseThrow();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
