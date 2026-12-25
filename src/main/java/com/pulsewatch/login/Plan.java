package com.pulsewatch.login;

/** What an account may use. The names are stored in the database. */
public enum Plan {

    FREE("Free", 3),
    PRO("Pro", 25),
    /** Only for whoever runs this server. */
    UNLIMITED("Unlimited", null);

    private final String label;
    private final Integer monitorLimit;

    Plan(String label, Integer monitorLimit) {
        this.label = label;
        this.monitorLimit = monitorLimit;
    }

    public String label() {
        return label;
    }

    /** Null when there is no limit. */
    public Integer monitorLimit() {
        return monitorLimit;
    }

    public boolean allowsAnotherMonitor(long current) {
        return monitorLimit == null || current < monitorLimit;
    }
}
