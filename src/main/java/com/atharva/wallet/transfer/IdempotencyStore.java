package com.atharva.wallet.transfer;

import java.util.Optional;

import com.atharva.wallet.config.WalletProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Remembers which transfer an Idempotency-Key produced, so a retried request gets the original
 * result instead of paying twice. Redis is the fast path; the database's unique constraint on
 * (created_by, idempotency_key) still protects us if Redis is down or the key has expired.
 */
@Component
public class IdempotencyStore {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyStore.class);

    private final StringRedisTemplate redis;
    private final WalletProperties properties;

    public IdempotencyStore(StringRedisTemplate redis, WalletProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public Optional<Long> findTransferId(Long userId, String idempotencyKey) {
        try {
            return Optional.ofNullable(redis.opsForValue().get(key(userId, idempotencyKey))).map(Long::valueOf);
        } catch (DataAccessException ex) {
            log.warn("Idempotency lookup fell back to the database: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    public void remember(Long userId, String idempotencyKey, Long transferId) {
        try {
            redis.opsForValue().set(key(userId, idempotencyKey), String.valueOf(transferId),
                    properties.idempotency().ttl());
        } catch (DataAccessException ex) {
            log.warn("Could not cache idempotency key: {}", ex.getMessage());
        }
    }

    private static String key(Long userId, String idempotencyKey) {
        return "idem:" + userId + ":" + idempotencyKey;
    }
}
