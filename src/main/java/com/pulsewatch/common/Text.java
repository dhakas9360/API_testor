package com.pulsewatch.common;

public final class Text {

    private Text() {
    }

    /** Shortens text to fit a database column. */
    public static String truncate(String text, int maxLength) {
        return text == null || text.length() <= maxLength ? text : text.substring(0, maxLength);
    }
}
