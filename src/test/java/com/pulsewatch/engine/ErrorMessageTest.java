package com.pulsewatch.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class ErrorMessageTest {

    @Test
    void readsCommonJsonShapes() {
        assertThat(find("{\"code\":403,\"data\":null,\"message\":\"Token has Expired\"}")).isEqualTo("Token has Expired");
        assertThat(find("{\"error\":\"Authentication required\"}")).isEqualTo("Authentication required");
        assertThat(find("{\"error\":{\"message\":\"Nope\"}}")).isEqualTo("Nope");
    }

    @Test
    void readsPlainTextOnOneLine() {
        assertThat(find("  Too many\r\n requests ")).isEqualTo("Too many requests");
        assertThat(find("x".repeat(500))).hasSize(200);
    }

    @Test
    void ignoresWhatIsNotAMessage() {
        assertThat(find("")).isNull();
        assertThat(find("<html><body>Forbidden</body></html>")).isNull();
        assertThat(find("{\"code\":403}")).isNull();
        assertThat(find("{\"message\":\"cut off")).isNull();
    }

    @Test
    void masksSentValues() {
        assertThat(find("{\"message\":\"Invalid token s3cret-value\"}", "Bearer s3cret-value"))
                .isEqualTo("Invalid token ***");
    }

    private static String find(String body, String... sentValues) {
        return ErrorMessage.find(body.getBytes(StandardCharsets.UTF_8), List.of(sentValues));
    }
}
