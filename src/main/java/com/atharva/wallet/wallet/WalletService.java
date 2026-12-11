package com.atharva.wallet.wallet;

import java.math.BigDecimal;

import com.atharva.wallet.common.ConflictException;
import com.atharva.wallet.common.NotFoundException;
import com.atharva.wallet.common.PageResponse;
import com.atharva.wallet.wallet.WalletDtos.LedgerEntryResponse;
import com.atharva.wallet.wallet.WalletDtos.WalletResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletService {

    static final String DEFAULT_CURRENCY = "INR";

    private final WalletRepository wallets;
    private final LedgerEntryRepository ledger;

    public WalletService(WalletRepository wallets, LedgerEntryRepository ledger) {
        this.wallets = wallets;
        this.ledger = ledger;
    }

    @Transactional
    public WalletResponse create(Long userId) {
        if (wallets.existsByUserId(userId)) {
            throw new ConflictException("You already have a wallet");
        }
        return WalletResponse.from(wallets.save(new Wallet(userId, DEFAULT_CURRENCY)));
    }

    @Transactional(readOnly = true)
    public WalletResponse getMine(Long userId) {
        return WalletResponse.from(findMine(userId));
    }

    @Transactional
    public WalletResponse topUp(Long userId, BigDecimal amount) {
        Wallet wallet = findMine(userId);
        wallet.credit(amount);
        ledger.save(LedgerEntry.credit(wallet, null, amount, "Top-up"));
        return WalletResponse.from(wallet);
    }

    @Transactional(readOnly = true)
    public PageResponse<LedgerEntryResponse> history(Long userId, int page, int size) {
        Wallet wallet = findMine(userId);
        return PageResponse.from(
                ledger.findByWalletIdOrderByCreatedAtDescIdDesc(wallet.getId(), PageRequest.of(page, size)),
                LedgerEntryResponse::from);
    }

    private Wallet findMine(Long userId) {
        return wallets.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("You don't have a wallet yet. Create one first."));
    }
}
