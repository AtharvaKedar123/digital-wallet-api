package com.atharva.wallet.transfer;

import java.math.BigDecimal;

import com.atharva.wallet.common.BadRequestException;
import com.atharva.wallet.common.NotFoundException;
import com.atharva.wallet.transfer.TransferDtos.TransferRequest;
import com.atharva.wallet.wallet.LedgerEntry;
import com.atharva.wallet.wallet.LedgerEntryRepository;
import com.atharva.wallet.wallet.Wallet;
import com.atharva.wallet.wallet.WalletRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves money in ONE database transaction: debit, credit, the transfer record and both ledger
 * entries all commit together or not at all.
 *
 * <p>This lives in its own bean on purpose: {@code @Transactional} works through a Spring proxy,
 * so if {@link TransferService} called a transactional method on itself the proxy would be
 * bypassed and no transaction would start. Keeping the retry loop in TransferService and the
 * transaction here also means every retry runs in a fresh transaction with fresh data.
 */
@Component
public class TransferExecutor {

    private final WalletRepository wallets;
    private final TransferRepository transfers;
    private final LedgerEntryRepository ledger;

    public TransferExecutor(WalletRepository wallets, TransferRepository transfers, LedgerEntryRepository ledger) {
        this.wallets = wallets;
        this.transfers = transfers;
        this.ledger = ledger;
    }

    @Transactional
    public Transfer execute(Long userId, String idempotencyKey, TransferRequest request) {
        Wallet from = wallets.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("You don't have a wallet yet. Create one first."));
        if (from.getId().equals(request.toWalletId())) {
            throw new BadRequestException("You can't transfer money to your own wallet");
        }
        Wallet to = wallets.findById(request.toWalletId())
                .orElseThrow(() -> new NotFoundException("Recipient wallet not found"));
        if (!from.getCurrency().equals(to.getCurrency())) {
            throw new BadRequestException("Both wallets must use the same currency");
        }

        BigDecimal amount = request.amount();
        from.debit(amount);   // throws InsufficientFundsException before anything is written
        to.credit(amount);

        Transfer transfer = transfers.save(
                new Transfer(from.getId(), to.getId(), amount, request.note(), idempotencyKey, userId));
        ledger.save(LedgerEntry.debit(from, transfer.getId(), amount, "Transfer to wallet " + to.getId()));
        ledger.save(LedgerEntry.credit(to, transfer.getId(), amount, "Transfer from wallet " + from.getId()));

        // The two wallet UPDATEs run at commit and include "WHERE version = ?". If another transaction
        // changed either wallet since we read it, the commit fails with an optimistic-locking exception.
        return transfer;
    }
}
