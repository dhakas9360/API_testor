package com.pulsewatch.login;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Accounts {

    /**
     * @param subscriptionId null before the first upgrade is started
     * @param proEndsAt      set while payments have stopped, and null otherwise
     */
    public record Customer(String email, Plan plan, String subscriptionId, Instant proEndsAt) {
    }

    /** Created by the database migration. */
    private static final String OPERATOR = "operator";

    private final AccountRepository repository;
    private final PasswordEncoder encoder;
    private final LoginProperties login;

    Accounts(AccountRepository repository, PasswordEncoder encoder, LoginProperties login) {
        this.repository = repository;
        this.encoder = encoder;
        this.login = login;
    }

    /** The account of whoever runs this server. */
    public long operatorId() {
        return repository.findByEmail(OPERATOR).orElseThrow().getId();
    }

    public Customer customer(Long accountId) {
        Account account = repository.findById(accountId).orElseThrow();
        return new Customer(
                account.getEmail(), account.getPlan(), account.getSubscriptionId(), account.getProEndsAt());
    }

    /** Returns false, and changes nothing, when {@code previous} is no longer the account's subscription. */
    public boolean replaceSubscription(Long accountId, String previous, String next) {
        return repository.replaceSubscription(accountId, previous == null ? "" : previous, next) == 1;
    }

    public boolean hasSubscription(String subscriptionId) {
        return repository.existsBySubscriptionId(subscriptionId);
    }

    /** The subscriptions of all accounts that are on Pro now. */
    public List<String> proSubscriptions() {
        return repository.findProSubscriptions();
    }

    /** Returns the account that this moved from Free to Pro, if any. Also calls off a planned end of Pro. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Long> startPro(String subscriptionId) {
        return repository.findAndLockBySubscription(subscriptionId).filter(Account::startPro).map(Account::getId);
    }

    /** Returns true when this decided when Pro ends, and false when that was decided before or there is no Pro to end. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean letProEndAt(String subscriptionId, Instant end) {
        return repository.findAndLockBySubscription(subscriptionId).filter(account -> account.letProEndAt(end)).isPresent();
    }

    /** Returns the account that this moved from Pro to Free, if any. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Long> endProIfDue(String subscriptionId, Instant now) {
        return repository.findAndLockBySubscription(subscriptionId).filter(account -> account.endProIfDue(now))
                .map(Account::getId);
    }

    public Plan planOf(Long accountId) {
        return repository.findById(accountId).orElseThrow().getPlan();
    }

    /** Locks the account until the transaction ends, so that requests arriving together are counted one by one. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Plan lockPlanOf(Long accountId) {
        return repository.findAndLock(accountId).orElseThrow().getPlan();
    }

    /** Returns false when the address already has an account. */
    boolean signUp(String email, String password) {
        if (email.strip().equalsIgnoreCase(login.username())) {
            return false;
        }
        try {
            repository.saveAndFlush(new Account(normalize(email), encoder.encode(password)));
            return true;
        } catch (DataIntegrityViolationException e) {
            return false; // decided by the unique key, so two sign-ups at the same moment can't both succeed
        }
    }

    Optional<Account> findCustomer(String email) {
        return repository.findByEmail(normalize(email)).filter(account -> account.getPasswordHash() != null);
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
