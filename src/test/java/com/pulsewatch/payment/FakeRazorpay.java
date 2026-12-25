package com.pulsewatch.payment;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Answers like Razorpay's API, as far as its documentation describes it. */
class FakeRazorpay {

    static final String KEY_ID = "rzp_test_fake";
    static final String KEY_SECRET = "fake-secret";
    static final String WEBHOOK_SECRET = "fake-webhook-secret";
    static final String PLAN_ID = "plan_00000000000001";
    private static final Pattern PLAN_FIELD = Pattern.compile("\"plan_id\":\"([^\"]+)\"");

    /** Subscription id to its plan and its status. */
    final Map<String, String[]> subscriptions = new ConcurrentHashMap<>();
    /** Bodies of the requests that created a subscription. */
    final List<String> created = new CopyOnWriteArrayList<>();
    volatile boolean down;
    private final HttpServer server;

    FakeRazorpay(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.setExecutor(Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", this::handle);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void reset() {
        subscriptions.clear();
        created.clear();
        down = false;
    }

    void setStatus(String subscriptionId, String status) {
        subscriptions.get(subscriptionId)[1] = status;
    }

    void stop() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String login = Base64.getEncoder()
                .encodeToString((KEY_ID + ":" + KEY_SECRET).getBytes(StandardCharsets.UTF_8));
        String request = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (down) {
            answer(exchange, 500, "{}");
        } else if (!("Basic " + login).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            answer(exchange, 401, error("Authentication failed"));
        } else if (request.equals("GET /v1/plans/" + PLAN_ID)) {
            answer(exchange, 200, """
                    {"id": "%s", "entity": "plan", "interval": 1, "period": "monthly",
                     "item": {"name": "Pro", "amount": 49900, "currency": "INR"}, "notes": []}""".formatted(PLAN_ID));
        } else if (request.equals("POST /v1/subscriptions")) {
            Matcher plan = PLAN_FIELD.matcher(body);
            plan.find();
            created.add(body);
            String id = "sub_%014d".formatted(created.size());
            subscriptions.put(id, new String[] {plan.group(1), "created"});
            answer(exchange, 200, subscription(id));
        } else if (request.startsWith("GET /v1/subscriptions/")) {
            String id = request.substring(request.lastIndexOf('/') + 1);
            if (subscriptions.containsKey(id)) {
                answer(exchange, 200, subscription(id));
            } else {
                answer(exchange, 400, error("The ID provided is invalid or could not be found."));
            }
        } else {
            answer(exchange, 404, "{}");
        }
    }

    private String subscription(String id) {
        return """
                {"id": "%s", "entity": "subscription", "plan_id": "%s", "customer_id": null, "status": "%s",
                 "paid_count": 0, "short_url": "https://rzp.io/i/fake"}"""
                .formatted(id, subscriptions.get(id)[0], subscriptions.get(id)[1]);
    }

    private static String error(String description) {
        return "{\"error\": {\"code\": \"BAD_REQUEST_ERROR\", \"description\": \"" + description + "\"}}";
    }

    private static void answer(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
