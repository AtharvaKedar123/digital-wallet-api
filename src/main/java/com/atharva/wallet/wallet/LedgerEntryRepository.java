package com.atharva.wallet.wallet;

import java.math.BigDecimal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    Page<LedgerEntry> findByWalletIdOrderByCreatedAtDescIdDesc(Long walletId, Pageable pageable);

    /** Credits minus debits for one wallet: must always equal its balance. */
    @Query("""
            select coalesce(sum(case when e.type = com.atharva.wallet.wallet.LedgerEntry.Type.CREDIT
                                     then e.amount else -e.amount end), 0)
            from LedgerEntry e where e.walletId = :walletId
            """)
    BigDecimal netAmount(@Param("walletId") Long walletId);
}
