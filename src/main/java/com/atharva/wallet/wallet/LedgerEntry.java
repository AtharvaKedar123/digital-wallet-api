package com.atharva.wallet.wallet;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One immutable line in the double-entry ledger. Every transfer writes a DEBIT on the sender
 * and a matching CREDIT on the receiver, so the sum of all entries always reconciles with the
 * wallet balances and every balance change can be audited.
 */
@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    public enum Type { DEBIT, CREDIT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "wallet_id", nullable = false, updatable = false)
    private Long walletId;

    @Column(name = "transfer_id", updatable = false)
    private Long transferId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private Type type;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal balanceAfter;

    @Column(nullable = false, length = 140, updatable = false)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected LedgerEntry() {
    }

    private LedgerEntry(Wallet wallet, Long transferId, Type type, BigDecimal amount, String description) {
        this.walletId = wallet.getId();
        this.transferId = transferId;
        this.type = type;
        this.amount = amount;
        this.balanceAfter = wallet.getBalance();
        this.description = description;
    }

    /** Records a debit; call after the wallet has been debited so balanceAfter is correct. */
    public static LedgerEntry debit(Wallet wallet, Long transferId, BigDecimal amount, String description) {
        return new LedgerEntry(wallet, transferId, Type.DEBIT, amount, description);
    }

    /** Records a credit; call after the wallet has been credited so balanceAfter is correct. */
    public static LedgerEntry credit(Wallet wallet, Long transferId, BigDecimal amount, String description) {
        return new LedgerEntry(wallet, transferId, Type.CREDIT, amount, description);
    }

    public Long getId() {
        return id;
    }

    public Long getWalletId() {
        return walletId;
    }

    public Long getTransferId() {
        return transferId;
    }

    public Type getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
