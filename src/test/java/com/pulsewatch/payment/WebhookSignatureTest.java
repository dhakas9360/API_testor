package com.pulsewatch.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class WebhookSignatureTest {

    @Test
    void matchesThePublishedHmacSha256Example() { // RFC 4231, test case 2
        byte[] body = "what do ya want for nothing?".getBytes(StandardCharsets.UTF_8);
        String signature = "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843";

        assertThat(WebhookSignature.matches(body, signature, "Jefe")).isTrue();
        assertThat(WebhookSignature.matches(body, signature.replace('5', '6'), "Jefe")).isFalse();
    }
}
