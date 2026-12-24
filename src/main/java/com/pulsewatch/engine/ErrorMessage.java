package com.pulsewatch.engine;

import com.pulsewatch.common.Text;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Finds the explanation in an error response, such as "Token has expired". */
final class ErrorMessage {

    private static final int MAX_LENGTH = 200;
    private static final int MIN_SECRET_LENGTH = 6;
    private static final String[] FIELDS = {"message", "error_description", "detail", "error", "title"};

    private ErrorMessage() {
    }

    /** Returns null if there is nothing readable. Sent header values are masked in case the server repeats them. */
    static String find(byte[] body, Collection<String> sentValues) {
        String text = new String(body, StandardCharsets.UTF_8).strip();
        String message = text.startsWith("{") ? fromJson(text) : text.startsWith("<") ? null : text;
        if (message == null || message.isBlank()) {
            return null;
        }
        for (String value : sentValues) {
            for (String part : value.split(" ")) { // "Bearer abc" may be repeated as just "abc"
                if (part.length() >= MIN_SECRET_LENGTH) {
                    message = message.replace(part, "***");
                }
            }
        }
        return Text.truncate(message.replaceAll("[\\s\\p{Cntrl}]+", " ").strip(), MAX_LENGTH);
    }

    private static String fromJson(String text) {
        try {
            JsonNode root = JsonMapper.shared().readTree(text);
            JsonNode nested = root.path("error");
            String message = firstText(root);
            return message == null && nested.isObject() ? firstText(nested) : message;
        } catch (JacksonException e) {
            return null;
        }
    }

    private static String firstText(JsonNode node) {
        for (String field : FIELDS) {
            JsonNode value = node.path(field);
            if (value.isString() && !value.asString().isBlank()) {
                return value.asString();
            }
        }
        return null;
    }
}
