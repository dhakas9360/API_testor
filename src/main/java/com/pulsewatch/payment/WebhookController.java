package com.pulsewatch.payment;

import java.io.IOException;
import java.io.InputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Razorpay calls this when something happens to a subscription. Anyone can reach it, so only signed messages count.
 *
 * <p>A message only says which subscription to look at; its current state is then read from Razorpay. That makes messages
 * that are repeated, late or out of order harmless. Any answer other than 2xx makes Razorpay try again for 24 hours.
 */
@RestController
class WebhookController {

    private static final int MAX_BYTES = 256 * 1024;
    private static final Logger log = LoggerFactory.getLogger(WebhookController.class);

    private final PaymentProperties properties;
    private final SubscriptionSync sync;
    private final JsonMapper json;

    WebhookController(PaymentProperties properties, SubscriptionSync sync, JsonMapper json) {
        this.properties = properties;
        this.sync = sync;
        this.json = json;
    }

    @PostMapping("/webhooks/payments")
    ResponseEntity<Void> receive(
            InputStream request, @RequestHeader(name = "X-Razorpay-Signature", required = false) String signature)
            throws IOException {
        if (!properties.isEnabled()) {
            return ResponseEntity.notFound().build();
        }
        byte[] body = request.readNBytes(MAX_BYTES + 1);
        if (body.length > MAX_BYTES) {
            return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).build();
        }
        if (!WebhookSignature.matches(body, signature, properties.webhookSecret())) {
            log.warn("Refused a payment webhook whose signature is missing or wrong");
            return ResponseEntity.badRequest().build();
        }
        String subscriptionId = subscriptionId(body);
        if (!subscriptionId.isEmpty()) {
            sync.update(subscriptionId);
        }
        return ResponseEntity.ok().build();
    }

    /** Empty when the message is not about a subscription. */
    private String subscriptionId(byte[] body) {
        try {
            JsonNode id = json.readTree(body).at("/payload/subscription/entity/id");
            return id.isString() ? id.stringValue() : "";
        } catch (JacksonException e) {
            return "";
        }
    }
}
