package com.pulsewatch.login;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByEmail(String email);

    /**
     * Makes other transactions that lock the same account wait until this one ends. Written in SQL, because Hibernate's own
     * lock ends with "for update of a1_0", which TiDB Cloud refuses: it looks for a table with that name.
     */
    @Query(value = "select * from accounts where id = :id for update", nativeQuery = true)
    Optional<Account> findAndLock(Long id);

    /** Returns 1 when the account still had {@code previous}, where an empty text means none, and otherwise 0. */
    @Transactional
    @Modifying
    @Query("""
            update Account a set a.subscriptionId = :next
            where a.id = :id and coalesce(a.subscriptionId, '') = :previous""")
    int replaceSubscription(Long id, String previous, String next);

    boolean existsBySubscriptionId(String subscriptionId);

    /** Locks like {@link #findAndLock}. */
    @Query(value = "select * from accounts where subscription_id = :subscriptionId for update", nativeQuery = true)
    Optional<Account> findAndLockBySubscription(String subscriptionId);

    @Query("""
            select a.subscriptionId from Account a
            where a.plan = com.pulsewatch.login.Plan.PRO and a.subscriptionId is not null""")
    List<String> findProSubscriptions();
}
