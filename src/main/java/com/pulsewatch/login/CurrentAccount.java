package com.pulsewatch.login;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** The account that sent the current web request. */
@Component
public class CurrentAccount {

    public long id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof SignedInAccount account) {
            return account.accountId();
        }
        throw new AccessDeniedException("No account is signed in");
    }
}
