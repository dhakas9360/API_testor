package com.pulsewatch.engine;

import com.pulsewatch.monitor.MonitorTarget;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.channels.UnresolvedAddressException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Component;

/** Sends one HTTP request and compares the status code with the expected one. */
@Component
class HttpChecker {

    // Redirects are not followed, so a monitor can expect a 301 or 302.
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    CheckOutcome check(MonitorTarget target) throws InterruptedException {
        Instant checkedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        long start = System.nanoTime();
        Integer status = null;
        String error;
        try {
            status = send(target);
            error = status == target.expectedStatus()
                    ? null
                    : "Expected status " + target.expectedStatus() + " but got " + status;
        } catch (TimeoutException e) {
            error = "No complete response within " + target.timeoutMs() + " ms";
        } catch (ExecutionException e) {
            error = describe(e.getCause());
        } catch (IllegalArgumentException e) {
            error = "Invalid request: " + e.getMessage();
        }
        long latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        return new CheckOutcome(checkedAt, status, latencyMs, error);
    }

    /** The timeout covers the whole exchange, including a body that arrives slowly. */
    private int send(MonitorTarget target) throws InterruptedException, ExecutionException, TimeoutException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(target.url()))
                .method(target.method().name(), BodyPublishers.noBody())
                .header("User-Agent", "PulseWatch")
                .build();
        CompletableFuture<HttpResponse<Void>> response = client.sendAsync(request, BodyHandlers.discarding());
        try {
            return response.get(target.timeoutMs(), TimeUnit.MILLISECONDS).statusCode();
        } finally {
            response.cancel(true); // does nothing once the exchange has finished
        }
    }

    private static String describe(Throwable cause) {
        for (Throwable t = cause; t != null; t = t.getCause()) {
            if (t instanceof UnresolvedAddressException) {
                return "Host name could not be resolved";
            }
        }
        if (cause instanceof ConnectException) {
            return "Connection failed";
        }
        String message = cause.getMessage();
        return cause.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }
}
