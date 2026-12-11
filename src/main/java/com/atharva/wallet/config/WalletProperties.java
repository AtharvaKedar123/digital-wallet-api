package com.atharva.wallet.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Tunable business settings, bound from the {@code wallet.*} keys in application.yml.
 */
@ConfigurationProperties(prefix = "wallet")
public record WalletProperties(RateLimit rateLimit, Idempotency idempotency, Transfer transfer) {

    /** Maximum authenticated API requests one user may make per minute. */
    public record RateLimit(int requestsPerMinute) {
    }

    /** How long an Idempotency-Key is remembered in Redis. */
    public record Idempotency(Duration ttl) {
    }

    /** How many times a transfer is retried after an optimistic-locking conflict. */
    public record Transfer(int maxAttempts) {
    }
}
