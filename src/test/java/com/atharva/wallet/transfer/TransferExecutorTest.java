package com.atharva.wallet.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import com.atharva.wallet.common.BadRequestException;
import com.atharva.wallet.common.InsufficientFundsException;
import com.atharva.wallet.common.NotFoundException;
import com.atharva.wallet.transfer.TransferDtos.TransferRequest;
import com.atharva.wallet.wallet.LedgerEntry;
import com.atharva.wallet.wallet.LedgerEntryRepository;
import com.atharva.wallet.wallet.Wallet;
import com.atharva.wallet.wallet.WalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class TransferExecutorTest {

    @Mock
    WalletRepository wallets;
    @Mock
    TransferRepository transfers;
    @Mock
    LedgerEntryRepository ledger;
    @InjectMocks
    TransferExecutor executor;

    Wallet alice;
    Wallet bob;

    @BeforeEach
    void setUp() {
        alice = wallet(10L, 1L, "INR", "100.00");
        bob = wallet(20L, 2L, "INR", "0.00");
    }

    @Test
    void movesMoneyAndWritesBothLedgerEntries() {
        when(wallets.findByUserId(1L)).thenReturn(Optional.of(alice));
        when(wallets.findById(20L)).thenReturn(Optional.of(bob));
        when(transfers.save(any(Transfer.class))).thenAnswer(inv -> {
            Transfer t = inv.getArgument(0);
            ReflectionTestUtils.setField(t, "id", 99L);
            return t;
        });

        Transfer result = executor.execute(1L, "key-12345", new TransferRequest(20L, new BigDecimal("30.00"), "rent"));

        assertThat(alice.getBalance()).isEqualByComparingTo("70.00");
        assertThat(bob.getBalance()).isEqualByComparingTo("30.00");
        assertThat(result.getId()).isEqualTo(99L);

        ArgumentCaptor<LedgerEntry> entries = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledger, times(2)).save(entries.capture());
        List<LedgerEntry> saved = entries.getAllValues();
        assertThat(saved).extracting(LedgerEntry::getType).containsExactly(LedgerEntry.Type.DEBIT, LedgerEntry.Type.CREDIT);
        assertThat(saved).extracting(LedgerEntry::getWalletId).containsExactly(10L, 20L);
        assertThat(saved).extracting(LedgerEntry::getTransferId).containsOnly(99L);
        assertThat(saved.get(0).getBalanceAfter()).isEqualByComparingTo("70.00");
    }

    @Test
    void insufficientFundsWritesNothing() {
        when(wallets.findByUserId(1L)).thenReturn(Optional.of(alice));
        when(wallets.findById(20L)).thenReturn(Optional.of(bob));

        assertThatThrownBy(() -> executor.execute(1L, "key-12345", new TransferRequest(20L, new BigDecimal("100.01"), null)))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(alice.getBalance()).isEqualByComparingTo("100.00");
        assertThat(bob.getBalance()).isEqualByComparingTo("0.00");
        verify(transfers, never()).save(any());
        verify(ledger, never()).save(any());
    }

    @Test
    void cannotPayYourOwnWallet() {
        when(wallets.findByUserId(1L)).thenReturn(Optional.of(alice));
        assertThatThrownBy(() -> executor.execute(1L, "key-12345", new TransferRequest(10L, BigDecimal.TEN, null)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void unknownRecipientIsNotFound() {
        when(wallets.findByUserId(1L)).thenReturn(Optional.of(alice));
        when(wallets.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> executor.execute(1L, "key-12345", new TransferRequest(404L, BigDecimal.TEN, null)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void currenciesMustMatch() {
        Wallet usd = wallet(30L, 3L, "USD", "0.00");
        when(wallets.findByUserId(1L)).thenReturn(Optional.of(alice));
        when(wallets.findById(30L)).thenReturn(Optional.of(usd));
        assertThatThrownBy(() -> executor.execute(1L, "key-12345", new TransferRequest(30L, BigDecimal.TEN, null)))
                .isInstanceOf(BadRequestException.class);
    }

    private static Wallet wallet(Long id, Long userId, String currency, String balance) {
        Wallet w = new Wallet(userId, currency);
        ReflectionTestUtils.setField(w, "id", id);
        ReflectionTestUtils.setField(w, "balance", new BigDecimal(balance));
        return w;
    }
}
