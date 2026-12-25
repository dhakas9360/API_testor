package com.pulsewatch.login;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param password empty turns the login off, which is only allowed when no other computer can connect
 * @param signUp   lets anyone who can reach the server create an account
 */
@ConfigurationProperties("pulsewatch.login")
record LoginProperties(
        @DefaultValue("admin") String username, @DefaultValue("") String password, @DefaultValue("false") boolean signUp) {

    static final int MIN_LENGTH = 12;

    // Not a @Size constraint, because Spring Boot would print the rejected password in the log.
    LoginProperties {
        if (!password.isEmpty() && password.strip().length() < MIN_LENGTH) {
            throw new IllegalArgumentException("pulsewatch.login.password must have at least " + MIN_LENGTH + " characters");
        }
    }

    boolean isEnabled() {
        return !password.isEmpty();
    }

    @Override
    public String toString() {
        return "LoginProperties[username=" + username + "]";
    }
}
