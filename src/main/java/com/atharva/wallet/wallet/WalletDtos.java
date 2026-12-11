package com.atharva.wallet.wallet;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public final class WalletDtos {

    private WalletDtos() {
    }

    public record WalletResponse(Long id, String currency, BigDecimal balance, Instant createdAt) {
        static WalletResponse from(Wallet wallet) {
            return new WalletResponse(wallet.getId(), wallet.getCurrency(), wallet.getBalance(), wallet.getCreatedAt());
        }
    }

    public record TopUpRequest(
            @NotNull @DecimalMin(value = "0.01") @DecimalMax(value = "100000.00", message = "must be at most 100000.00 per top-up")
            @Digits(integer = 17, fraction = 2) BigDecimal amount) {
    }

    public record LedgerEntryResponse(Long id, LedgerEntry.Type type, BigDecimal amount, BigDecimal balanceAfter,
                                      String description, Long transferId, Instant createdAt) {
        static LedgerEntryResponse from(LedgerEntry e) {
            return new LedgerEntryResponse(e.getId(), e.getType(), e.getAmount(), e.getBalanceAfter(),
                    e.getDescription(), e.getTransferId(), e.getCreatedAt());
        }
    }
}
