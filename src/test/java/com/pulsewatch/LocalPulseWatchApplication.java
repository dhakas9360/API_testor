package com.pulsewatch;

import org.springframework.boot.SpringApplication;

/** Runs the real application on an in-memory H2 database. Data is lost on shutdown. */
public class LocalPulseWatchApplication {

    public static void main(String[] args) {
        SpringApplication.from(PulseWatchApplication::main)
                .withAdditionalProfiles("h2")
                .run(args);
    }
}
