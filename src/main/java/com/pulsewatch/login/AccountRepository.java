package com.pulsewatch.login;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByEmail(String email);

    /** Makes other transactions that lock the same account wait until this one ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findAndLock(Long id);

    /** Returns 1 when the account still had {@code previous}, where an empty text means none, and otherwise 0. */
    @Transactional
    @Modifying
    @Query("""
            update Account a set a.subscriptionId = :next
            where a.id = :id and coalesce(a.subscriptionId, '') = :previous""")
    int replaceSubscription(Long id, String previous, String next);

    boolean existsBySubscriptionId(String subscriptionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.subscriptionId = :subscriptionId")
    Optional<Account> findAndLockBySubscription(String subscriptionId);

    @Query("""
            select a.subscriptionId from Account a
            where a.plan = com.pulsewatch.login.Plan.PRO and a.subscriptionId is not null""")
    List<String> findProSubscriptions();
}
