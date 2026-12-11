package com.atharva.wallet.transfer;

import java.util.Optional;
import java.util.regex.Pattern;

import com.atharva.wallet.common.BadRequestException;
import com.atharva.wallet.common.ConflictException;
import com.atharva.wallet.common.NotFoundException;
import com.atharva.wallet.config.WalletProperties;
import com.atharva.wallet.transfer.TransferDtos.TransferRequest;
import com.atharva.wallet.transfer.TransferDtos.TransferResult;
import com.atharva.wallet.wallet.Wallet;
import com.atharva.wallet.wallet.WalletRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entry point for payments. Adds the two things a single transaction can't give us:
 * idempotency (a retried request never pays twice) and retries after optimistic-locking conflicts.
 */
@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);
    private static final Pattern KEY_FORMAT = Pattern.compile("[A-Za-z0-9_-]{8,64}");

    private final TransferExecutor executor;
    private final TransferRepository transfers;
    private final WalletRepository wallets;
    private final IdempotencyStore idempotencyStore;
    private final int maxAttempts;

    public TransferService(TransferExecutor executor, TransferRepository transfers, WalletRepository wallets,
                           IdempotencyStore idempotencyStore, WalletProperties properties) {
        this.executor = executor;
        this.transfers = transfers;
        this.wallets = wallets;
        this.idempotencyStore = idempotencyStore;
        this.maxAttempts = properties.transfer().maxAttempts();
    }

    public TransferResult transfer(Long userId, String idempotencyKey, TransferRequest request) {
        if (!KEY_FORMAT.matcher(idempotencyKey).matches()) {
            throw new BadRequestException("Idempotency-Key must be 8-64 characters: letters, digits, '-' or '_'");
        }

        Optional<Transfer> earlier = findEarlier(userId, idempotencyKey);
        if (earlier.isPresent()) {
            return replay(earlier.get(), request);
        }

        for (int attempt = 1; ; attempt++) {
            try {
                Transfer transfer = executor.execute(userId, idempotencyKey, request);
                idempotencyStore.remember(userId, idempotencyKey, transfer.getId());
                return new TransferResult(transfer, false);
            } catch (OptimisticLockingFailureException ex) {
                if (attempt >= maxAttempts) {
                    log.warn("Transfer for user {} gave up after {} conflicting attempts", userId, attempt);
                    throw new ConflictException("The wallet is busy with other payments. Please retry.");
                }
                backOff(attempt);
            } catch (DataIntegrityViolationException ex) {
                // Two requests with the same key raced past the lookup; the unique constraint stopped the second.
                return transfers.findByCreatedByAndIdempotencyKey(userId, idempotencyKey)
                        .map(t -> replay(t, request))
                        .orElseThrow(() -> ex);
            }
        }
    }

    @Transactional(readOnly = true)
    public Transfer get(Long userId, Long transferId) {
        Wallet mine = wallets.findByUserId(userId).orElseThrow(() -> new NotFoundException("Transfer not found"));
        return transfers.findById(transferId)
                .filter(t -> t.getFromWalletId().equals(mine.getId()) || t.getToWalletId().equals(mine.getId()))
                .orElseThrow(() -> new NotFoundException("Transfer not found"));
    }

    private Optional<Transfer> findEarlier(Long userId, String idempotencyKey) {
        return idempotencyStore.findTransferId(userId, idempotencyKey)
                .flatMap(transfers::findById)
                .or(() -> transfers.findByCreatedByAndIdempotencyKey(userId, idempotencyKey));
    }

    /** Same key must mean the same payment; reusing a key for a different payment is a client bug. */
    private TransferResult replay(Transfer earlier, TransferRequest request) {
        boolean samePayment = earlier.getToWalletId().equals(request.toWalletId())
                && earlier.getAmount().compareTo(request.amount()) == 0;
        if (!samePayment) {
            throw new ConflictException("This Idempotency-Key was already used for a different payment");
        }
        return new TransferResult(earlier, true);
    }

    private static void backOff(int attempt) {
        try {
            Thread.sleep(10L * attempt + (long) (Math.random() * 10));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new ConflictException("Transfer interrupted. Please retry.");
        }
    }
}
