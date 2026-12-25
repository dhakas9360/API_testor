package com.pulsewatch.login;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A customer, or whoever runs this server. */
@Entity
@Table(name = "accounts")
class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    /** Null for the operator, whose password is in the settings. */
    @Column(length = 200)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Plan plan = Plan.FREE;

    /** The latest one at Razorpay, paid or not. */
    @Column(unique = true, length = 40)
    private String subscriptionId;

    /** Set while payments have stopped, and null otherwise. */
    private Instant proEndsAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Account() {
        // for JPA
    }

    Account(String email, String passwordHash) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    Long getId() {
        return id;
    }

    String getEmail() {
        return email;
    }

    String getPasswordHash() {
        return passwordHash;
    }

    Plan getPlan() {
        return plan;
    }

    String getSubscriptionId() {
        return subscriptionId;
    }

    Instant getProEndsAt() {
        return proEndsAt;
    }

    /** Returns true when the plan changed. */
    boolean startPro() {
        proEndsAt = null;
        if (plan != Plan.FREE) {
            return false;
        }
        plan = Plan.PRO;
        return true;
    }

    /** Returns false when there is nothing to end, or when the end is set already: more bad news doesn't move it. */
    boolean letProEndAt(Instant end) {
        if (plan != Plan.PRO || proEndsAt != null) {
            return false;
        }
        proEndsAt = end;
        return true;
    }

    /** Returns true when the plan changed. */
    boolean endProIfDue(Instant now) {
        if (plan != Plan.PRO || proEndsAt == null || proEndsAt.isAfter(now)) {
            return false;
        }
        proEndsAt = null;
        plan = Plan.FREE;
        return true;
    }
}
