package com.atharva.wallet.transfer;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class TransferDtos {

    private TransferDtos() {
    }

    public record TransferRequest(
            @NotNull @Positive Long toWalletId,
            @NotNull @DecimalMin("0.01") @DecimalMax(value = "100000.00", message = "must be at most 100000.00 per transfer")
            @Digits(integer = 17, fraction = 2) BigDecimal amount,
            @Size(max = 140) String note) {
    }

    public record TransferResponse(Long id, Long fromWalletId, Long toWalletId, BigDecimal amount, String note,
                                   Transfer.Status status, Instant createdAt) {
        static TransferResponse from(Transfer t) {
            return new TransferResponse(t.getId(), t.getFromWalletId(), t.getToWalletId(), t.getAmount(),
                    t.getNote(), t.getStatus(), t.getCreatedAt());
        }
    }

    /** A transfer plus whether it was created now or replayed from an earlier request with the same key. */
    public record TransferResult(Transfer transfer, boolean replayed) {
    }
}
