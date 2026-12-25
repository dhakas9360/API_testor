package com.pulsewatch.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** The parts of Razorpay's subscription API that PulseWatch uses. */
@Component
class Razorpay {

    /** @param period for example "monthly"; with an interval of 3 the customer pays every 3 months */
    record Plan(String period, int interval, Item item) {
    }

    /** @param amount in the currency's smallest unit, so 49900 is 499 rupees */
    record Item(long amount, String currency) {
    }

    /** @param status see https://razorpay.com/docs/payments/subscriptions/states */
    record Subscription(String id, @JsonProperty("plan_id") String planId, String status) {

        private static final Set<String> ENDED = Set.of("cancelled", "completed", "expired");

        boolean isPaid() {
            return status.equals("active"); // "authenticated" only means that the customer agreed to be charged
        }

        boolean isWaitingForFirstPayment() {
            return status.equals("created");
        }

        /** A charge failed. The customer can pay with the same or another card, and the subscription goes on. */
        boolean hasFailedPayment() {
            return status.equals("pending") || status.equals("halted");
        }

        boolean hasEnded() {
            return ENDED.contains(status);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(Razorpay.class);

    private final RestClient client;

    Razorpay(PaymentProperties properties) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requests.setReadTimeout(Duration.ofSeconds(10));
        client = RestClient.builder()
                .requestFactory(requests)
                .baseUrl(properties.apiUrl().toString())
                .defaultHeaders(headers -> headers.setBasicAuth(properties.keyId(), properties.keySecret()))
                .build();
    }

    Plan plan(String id) {
        return call(() -> client.get().uri("/v1/plans/{id}", id).retrieve().body(Plan.class));
    }

    /** @param payments how many times the customer is charged before the subscription ends by itself */
    Subscription subscribe(String planId, int payments, long accountId) {
        return call(() -> client.post().uri("/v1/subscriptions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("plan_id", planId, "total_count", payments,
                        "notes", Map.of("account_id", String.valueOf(accountId))))
                .retrieve().body(Subscription.class));
    }

    /** Empty when these keys have no such subscription, which happens after moving from test keys to live ones. */
    Optional<Subscription> find(String id) {
        return call(() -> {
            try {
                return Optional.of(client.get().uri("/v1/subscriptions/{id}", id).retrieve().body(Subscription.class));
            } catch (HttpClientErrorException.BadRequest e) {
                return Optional.empty(); // this, and not 404, is Razorpay's answer to an unknown id
            }
        });
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException e) {
            log.warn("Razorpay request failed: {}", e.getMessage());
            throw new PaymentException(HttpStatus.BAD_GATEWAY,
                    "The payment service isn't answering, so nothing was charged. Try again in a minute.", e);
        }
    }
}
