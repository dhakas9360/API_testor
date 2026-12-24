package com.pulsewatch.monitor;

import com.pulsewatch.common.SecretCipher;
import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Validates and encrypts the headers sent with a monitor's checks. Error messages never contain a value. */
@Component
class RequestHeaders {

    private static final int MAX_HEADERS = 20;
    private static final Pattern NAME = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]{1,100}");
    private static final Pattern VALUE = Pattern.compile("[\\x20-\\x7E]{1,4000}");
    /** Set by the HTTP client itself, which refuses to let callers change them. */
    private static final Set<String> RESERVED = Set.of("connection", "content-length", "expect", "host", "upgrade");

    private final SecretCipher cipher;

    RequestHeaders(SecretCipher cipher) {
        this.cipher = cipher;
    }

    Map<String, String> encrypt(Map<String, String> requested) {
        return merge(requested == null ? Map.of() : requested, Map.of(), true);
    }

    /**
     * Applies an edit. No headers at all leaves them unchanged; a header without a value keeps its saved one.
     * Saved values are not carried over to another server, or an edit could be used to send them there.
     */
    Map<String, String> encryptChanges(Map<String, String> requested, Monitor monitor, String newUrl) {
        Map<String, String> saved = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        saved.putAll(monitor.getEncryptedHeaders());
        if (requested == null) {
            requested = new TreeMap<>();
            for (String name : saved.keySet()) {
                requested.put(name, null);
            }
        }
        return merge(requested, saved, sameServer(monitor.getUrl(), newUrl));
    }

    private Map<String, String> merge(Map<String, String> requested, Map<String, String> saved, boolean sameServer) {
        if (requested.size() > MAX_HEADERS) {
            throw invalid("At most " + MAX_HEADERS + " headers are allowed");
        }
        Map<String, String> result = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        requested.forEach((rawName, rawValue) -> {
            String name = rawName.strip();
            String value = rawValue == null ? "" : rawValue.strip();
            if (!NAME.matcher(name).matches()) {
                throw invalid("A header name may only contain letters, digits and symbols such as -");
            }
            if (RESERVED.contains(name.toLowerCase(Locale.ROOT))) {
                throw invalid("The " + name + " header is set automatically");
            }
            if (result.containsKey(name)) {
                throw invalid("The " + name + " header is listed twice");
            }
            result.put(name, value.isEmpty() ? keep(name, saved, sameServer) : encrypt(name, value));
        });
        return result;
    }

    private static String keep(String name, Map<String, String> saved, boolean sameServer) {
        String value = saved.isEmpty() ? null : saved.get(name);
        if (value == null) {
            throw invalid("Enter a value for " + name);
        }
        if (!sameServer) {
            throw invalid("The URL points to a different server, so enter the value for " + name + " again");
        }
        return value;
    }

    private String encrypt(String name, String value) {
        if (!VALUE.matcher(value).matches()) {
            throw invalid("The value for " + name + " must be one line of plain characters, 4000 at most");
        }
        if (!cipher.hasKey()) {
            throw invalid("Headers can't be saved until ENCRYPTION_KEY is set on the server");
        }
        return cipher.encrypt(value);
    }

    private static boolean sameServer(String oldUrl, String newUrl) {
        URI a = URI.create(oldUrl);
        URI b = URI.create(newUrl);
        return a.getScheme().equalsIgnoreCase(b.getScheme())
                && a.getHost().equalsIgnoreCase(b.getHost())
                && port(a) == port(b);
    }

    private static int port(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private static InvalidMonitorException invalid(String message) {
        return new InvalidMonitorException("headers", message);
    }
}
