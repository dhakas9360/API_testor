package com.pulsewatch.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.pulsewatch.common.SecretCipher;
import com.pulsewatch.common.ServerAddress;
import com.pulsewatch.monitor.CheckMethod;
import com.pulsewatch.monitor.MonitorTarget;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HttpCheckerTest {

    private final SecretCipher cipher = new SecretCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private final HttpChecker checker = new HttpChecker(cipher, new ServerAddress("127.0.0.1"));
    private final CountDownLatch testFinished = new CountDownLatch(1);
    private final ExecutorService serverThreads = Executors.newCachedThreadPool();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(serverThreads);
        server.createContext("/ok", exchange -> {
            byte[] body = "GET".equals(exchange.getRequestMethod()) ? "fine".getBytes() : new byte[0];
            exchange.sendResponseHeaders(200, body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/moved", exchange -> {
            exchange.getResponseHeaders().add("Location", "/ok");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/private", exchange -> {
            boolean allowed = "secret-token".equals(exchange.getRequestHeaders().getFirst("TOKEN"));
            byte[] body = (allowed ? "{\"message\":\"private data\"}" : "{\"message\":\"Token has Expired\"}").getBytes();
            exchange.sendResponseHeaders(allowed ? 200 : 403, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/slow-headers", exchange -> waitForTestEnd());
        server.createContext("/stream", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream;charset=UTF-8");
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write("data: hello\n\n".getBytes());
            exchange.getResponseBody().flush();
            waitForTestEnd();
        });
        server.createContext("/slow-body", exchange -> {
            exchange.sendResponseHeaders(200, 100);
            exchange.getResponseBody().write('x');
            exchange.getResponseBody().flush();
            waitForTestEnd();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        testFinished.countDown();
        server.stop(0);
        serverThreads.shutdownNow();
    }

    @Test
    void succeedsOnTheExpectedStatus() throws Exception {
        CheckOutcome outcome = check("/ok", CheckMethod.GET, 200, 5000);

        assertThat(outcome.error()).isNull();
        assertThat(outcome.statusCode()).isEqualTo(200);
    }

    @Test
    void supportsHead() throws Exception {
        assertThat(check("/ok", CheckMethod.HEAD, 200, 5000).successful()).isTrue();
    }

    @Test
    void failsOnAnotherStatus() throws Exception {
        CheckOutcome outcome = check("/ok", CheckMethod.GET, 204, 5000);

        assertThat(outcome.error()).isEqualTo("Expected status 204 but got 200");
        assertThat(outcome.statusCode()).isEqualTo(200);
    }

    @Test
    void sendsTheHeaders() throws Exception {
        assertThat(checkPrivate(200, Map.of("TOKEN", cipher.encrypt("secret-token"))).error()).isNull();
    }

    @Test
    void quotesTheServersErrorMessage() throws Exception {
        assertThat(checkPrivate(200, Map.of()).error())
                .isEqualTo("Expected status 200 but got 403: Token has Expired");
    }

    @Test
    void neverQuotesASuccessfulResponse() throws Exception {
        assertThat(checkPrivate(204, Map.of("TOKEN", cipher.encrypt("secret-token"))).error())
                .isEqualTo("Expected status 204 but got 200");
    }

    @Test
    void reportsHeadersItCannotDecrypt() throws Exception {
        assertThat(checkPrivate(200, Map.of("TOKEN", "damaged")).error()).startsWith("The saved headers can't be read");
    }

    @Test
    void doesNotFollowRedirects() throws Exception {
        assertThat(check("/moved", CheckMethod.GET, 302, 5000).successful()).isTrue();
    }

    @Test
    void timesOutWaitingForHeaders() throws Exception {
        assertTimedOut(check("/slow-headers", CheckMethod.GET, 200, 300));
    }

    @Test
    void timesOutWaitingForTheBody() throws Exception {
        assertTimedOut(check("/slow-body", CheckMethod.GET, 200, 300));
    }

    @Test
    void doesNotWaitForAnEventStreamToEnd() throws Exception {
        CheckOutcome outcome = check("/stream", CheckMethod.GET, 200, 5000);

        assertThat(outcome.error()).isNull();
        assertThat(outcome.latencyMs()).isLessThan(3000);
        assertThat(check("/stream", CheckMethod.GET, 204, 5000).error())
                .isEqualTo("Expected status 204 but got 200");
    }

    @Test
    void reportsRefusedConnection() throws Exception {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            unusedPort = socket.getLocalPort();
        }
        CheckOutcome outcome = checker.check(
                new MonitorTarget(1L, "http://127.0.0.1:" + unusedPort, CheckMethod.GET, 200, 5000, Map.of()));

        assertThat(outcome.error()).isEqualTo("Connection failed");
        assertThat(outcome.statusCode()).isNull();
    }

    private static void assertTimedOut(CheckOutcome outcome) {
        assertThat(outcome.error()).isEqualTo("No complete response within 300 ms");
        assertThat(outcome.latencyMs()).isBetween(290L, 3000L);
    }

    private CheckOutcome check(String path, CheckMethod method, int expectedStatus, int timeoutMs) throws Exception {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + path;
        return checker.check(new MonitorTarget(1L, url, method, expectedStatus, timeoutMs, Map.of()));
    }

    private CheckOutcome checkPrivate(int expectedStatus, Map<String, String> headers) throws Exception {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/private";
        return checker.check(new MonitorTarget(1L, url, CheckMethod.GET, expectedStatus, 5000, headers));
    }

    private void waitForTestEnd() {
        try {
            testFinished.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void aHostedServerDoesNotCheckPrivateAddresses() throws Exception {
        HttpChecker hosted = new HttpChecker(cipher, new ServerAddress("0.0.0.0"));
        String url = "http://localhost:" + server.getAddress().getPort() + "/ok";

        CheckOutcome outcome = hosted.check(new MonitorTarget(1L, url, CheckMethod.GET, 200, 1000, Map.of()));

        assertThat(outcome.statusCode()).isNull();
        assertThat(outcome.error()).contains("private address");
    }
}
