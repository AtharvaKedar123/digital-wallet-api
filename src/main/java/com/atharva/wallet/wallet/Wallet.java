package com.atharva.wallet.wallet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

import com.atharva.wallet.common.InsufficientFundsException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A user's wallet. The {@code @Version} column gives optimistic locking: if two transactions
 * load the same wallet and both try to save it, the second commit fails instead of silently
 * overwriting the first (the "lost update" problem).
 */
@Entity
@Table(name = "wallets")
public class Wallet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true, updatable = false)
    private Long userId;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance = BigDecimal.ZERO.setScale(2);

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Wallet() {
    }

    public Wallet(Long userId, String currency) {
        this.userId = userId;
        this.currency = currency;
    }

    public void credit(BigDecimal amount) {
        balance = balance.add(money(amount));
    }

    public void debit(BigDecimal amount) {
        BigDecimal value = money(amount);
        if (balance.compareTo(value) < 0) {
            throw new InsufficientFundsException("Insufficient funds: balance is " + balance + " " + currency);
        }
        balance = balance.subtract(value);
    }

    private static BigDecimal money(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
