package com.pulsewatch.engine;

import com.pulsewatch.common.SecretCipher;
import com.pulsewatch.common.ServerAddress;
import com.pulsewatch.monitor.MonitorTarget;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.channels.UnresolvedAddressException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Component;

/** Sends one HTTP request and compares the status code with the expected one. */
@Component
class HttpChecker {

    private static final int BODY_LIMIT = 8 * 1024;
    private static final String UNKNOWN_HOST = "Host name could not be resolved";

    // Redirects are not followed, so a monitor can expect a 301 or 302, and headers go to no other server.
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final SecretCipher cipher;
    private final ServerAddress serverAddress;

    HttpChecker(SecretCipher cipher, ServerAddress serverAddress) {
        this.cipher = cipher;
        this.serverAddress = serverAddress;
    }

    CheckOutcome check(MonitorTarget target) throws InterruptedException {
        Instant checkedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Map<String, String> headers = new HashMap<>();
        try {
            target.encryptedHeaders().forEach((name, value) -> headers.put(name, cipher.decrypt(value)));
        } catch (IllegalStateException e) {
            return new CheckOutcome(checkedAt, null, 0, "The saved headers can't be read, so enter them again");
        }
        String refused = refusal(URI.create(target.url()).getHost());
        if (refused != null) {
            return new CheckOutcome(checkedAt, null, 0, refused);
        }

        long start = System.nanoTime();
        Integer status = null;
        String error;
        try {
            HttpResponse<byte[]> response = send(target, headers);
            status = response.statusCode();
            error = status == target.expectedStatus() ? null : describe(response, target.expectedStatus(), headers);
        } catch (TimeoutException e) {
            error = "No complete response within " + target.timeoutMs() + " ms";
        } catch (ExecutionException e) {
            error = describe(e.getCause());
        } catch (IllegalArgumentException e) {
            error = "The URL or a header is not valid"; // the exception's own text may contain a header value
        }
        long latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        return new CheckOutcome(checkedAt, status, latencyMs, error);
    }

    /**
     * On a hosted server, a monitor must not be a way into the network behind it. The HTTP client looks the name up
     * again, but normally gets the same answer from the JVM's cache.
     */
    private String refusal(String host) {
        if (serverAddress.isLocalOnly()) {
            return null;
        }
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (!PublicAddress.isPublic(address)) {
                    return "The URL points to a private address, which a hosted PulseWatch does not check";
                }
            }
            return null;
        } catch (UnknownHostException e) {
            return UNKNOWN_HOST;
        }
    }

    /** The timeout covers the whole exchange, including a body that arrives slowly. */
    private HttpResponse<byte[]> send(MonitorTarget target, Map<String, String> headers)
            throws InterruptedException, ExecutionException, TimeoutException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(target.url()))
                .method(target.method().name(), BodyPublishers.noBody())
                .setHeader("User-Agent", "PulseWatch");
        headers.forEach(request::setHeader);
        CompletableFuture<HttpResponse<byte[]>> response =
                client.sendAsync(request.build(), info -> new LimitedBody(isEventStream(info) ? 0 : BODY_LIMIT));
        try {
            return response.get(target.timeoutMs(), TimeUnit.MILLISECONDS);
        } finally {
            response.cancel(true); // does nothing once the exchange has finished
        }
    }

    /** A live event stream stays open on purpose, so waiting for its end would always time out. */
    private static boolean isEventStream(HttpResponse.ResponseInfo info) {
        return info.headers().firstValue("Content-Type")
                .filter(type -> type.strip().toLowerCase(Locale.ROOT).startsWith("text/event-stream"))
                .isPresent();
    }

    private static String describe(HttpResponse<byte[]> response, int expected, Map<String, String> headers) {
        String error = "Expected status " + expected + " but got " + response.statusCode();
        // Only error responses are quoted: a successful one may contain real data, which must not be stored.
        String message = response.statusCode() < 400 ? null : ErrorMessage.find(response.body(), headers.values());
        return message == null ? error : error + ": " + message;
    }

    private static String describe(Throwable cause) {
        for (Throwable t = cause; t != null; t = t.getCause()) {
            if (t instanceof UnresolvedAddressException) {
                return UNKNOWN_HOST;
            }
        }
        if (cause instanceof ConnectException) {
            return "Connection failed";
        }
        String message = cause.getMessage();
        return cause.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }
}
