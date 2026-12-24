package com.pulsewatch.monitor;

/** A rule that needs more than the single field to check. Reported like any other validation error. */
public class InvalidMonitorException extends RuntimeException {

    private final String field;

    InvalidMonitorException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
