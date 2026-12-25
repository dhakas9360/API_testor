package com.pulsewatch.login;

import java.util.List;
import org.springframework.security.core.userdetails.User;

class SignedInAccount extends User {

    private final long accountId;

    SignedInAccount(long accountId, String username, String passwordHash) {
        super(username, passwordHash, List.of());
        this.accountId = accountId;
    }

    long accountId() {
        return accountId;
    }
}
