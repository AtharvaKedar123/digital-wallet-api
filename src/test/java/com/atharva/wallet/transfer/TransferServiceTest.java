package com.atharva.wallet.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;

import com.atharva.wallet.common.BadRequestException;
import com.atharva.wallet.common.ConflictException;
import com.atharva.wallet.config.WalletProperties;
import com.atharva.wallet.transfer.TransferDtos.TransferRequest;
import com.atharva.wallet.transfer.TransferDtos.TransferResult;
import com.atharva.wallet.wallet.WalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    private static final String KEY = "payment-0001";
    private static final int MAX_ATTEMPTS = 3;

    @Mock
    TransferExecutor executor;
    @Mock
    TransferRepository transfers;
    @Mock
    WalletRepository wallets;
    @Mock
    IdempotencyStore idempotencyStore;

    TransferService service;
    TransferRequest request = new TransferRequest(20L, new BigDecimal("25.00"), null);

    @BeforeEach
    void setUp() {
        WalletProperties props = new WalletProperties(new WalletProperties.RateLimit(60),
                new WalletProperties.Idempotency(Duration.ofHours(24)), new WalletProperties.Transfer(MAX_ATTEMPTS));
        service = new TransferService(executor, transfers, wallets, idempotencyStore, props);
    }

    @Test
    void newTransferRunsOnceAndRemembersTheKey() {
        when(idempotencyStore.findTransferId(1L, KEY)).thenReturn(Optional.empty());
        when(transfers.findByCreatedByAndIdempotencyKey(1L, KEY)).thenReturn(Optional.empty());
        when(executor.execute(1L, KEY, request)).thenReturn(transfer(42L, 20L, "25.00"));

        TransferResult result = service.transfer(1L, KEY, request);

        assertThat(result.replayed()).isFalse();
        assertThat(result.transfer().getId()).isEqualTo(42L);
        verify(idempotencyStore).remember(1L, KEY, 42L);
    }

    @Test
    void retriedRequestIsAnsweredFromRedisWithoutPayingAgain() {
        when(idempotencyStore.findTransferId(1L, KEY)).thenReturn(Optional.of(42L));
        when(transfers.findById(42L)).thenReturn(Optional.of(transfer(42L, 20L, "25.00")));

        TransferResult result = service.transfer(1L, KEY, request);

        assertThat(result.replayed()).isTrue();
        verify(executor, never()).execute(anyLong(), anyString(), any());
    }

    @Test
    void retriedRequestFallsBackToTheDatabaseWhenRedisHasNoKey() {
        when(idempotencyStore.findTransferId(1L, KEY)).thenReturn(Optional.empty());
        when(transfers.findByCreatedByAndIdempotencyKey(1L, KEY)).thenReturn(Optional.of(transfer(42L, 20L, "25.00")));

        assertThat(service.transfer(1L, KEY, request).replayed()).isTrue();
        verify(executor, never()).execute(anyLong(), anyString(), any());
    }

    @Test
    void reusingAKeyForADifferentPaymentIsRejected() {
        when(idempotencyStore.findTransferId(1L, KEY)).thenReturn(Optional.of(42L));
        when(transfers.findById(42L)).thenReturn(Optional.of(transfer(42L, 20L, "99.00")));

        assertThatThrownBy(() -> service.transfer(1L, KEY, request)).isInstanceOf(ConflictException.class);
    }

    @Test
    void optimisticLockConflictIsRetriedUntilItSucceeds() {
        when(idempotencyStore.findTransferId(1L, KEY)).thenReturn(Optional.empty());
        when(transfers.findByCreatedByAndIdempotencyKey(1L, KEY)).thenReturn(Optional.empty());
        when(executor.execute(1L, KEY, request))
                .thenThrow(new ObjectOptimisticLockingFailureException("Wallet", 10L))
                .thenThrow(new ObjectOptimisticLockingFailureException("Wallet", 10L))
                .thenReturn(transfer(42L, 20L, "25.00"));

        assertThat(service.transfer(1L, KEY, request).transfer().getId()).isEqualTo(42L);
        verify(executor, times(3)).execute(1L, KEY, request);
    }

    @Test
    void givesUpWithConflictAfterMaxAttempts() {
        when(idempotencyStore.findTransferId(1L, KEY)).thenReturn(Optional.empty());
        when(transfers.findByCreatedByAndIdempotencyKey(1L, KEY)).thenReturn(Optional.empty());
        when(executor.execute(1L, KEY, request)).thenThrow(new ObjectOptimisticLockingFailureException("Wallet", 10L));

        assertThatThrownBy(() -> service.transfer(1L, KEY, request)).isInstanceOf(ConflictException.class);
        verify(executor, times(MAX_ATTEMPTS)).execute(1L, KEY, request);
        verify(idempotencyStore, never()).remember(anyLong(), anyString(), anyLong());
    }

    @Test
    void concurrentDuplicateReturnsTheTransferThatWon() {
        when(idempotencyStore.findTransferId(1L, KEY)).thenReturn(Optional.empty());
        when(transfers.findByCreatedByAndIdempotencyKey(1L, KEY))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(transfer(42L, 20L, "25.00")));
        when(executor.execute(1L, KEY, request)).thenThrow(new DataIntegrityViolationException("uq_transfers_idempotency"));

        TransferResult result = service.transfer(1L, KEY, request);

        assertThat(result.replayed()).isTrue();
        assertThat(result.transfer().getId()).isEqualTo(42L);
    }

    @Test
    void malformedKeyIsRejectedBeforeAnyWork() {
        assertThatThrownBy(() -> service.transfer(1L, "short", request)).isInstanceOf(BadRequestException.class);
        verify(executor, never()).execute(anyLong(), anyString(), any());
    }

    private static Transfer transfer(Long id, Long toWalletId, String amount) {
        Transfer t = new Transfer(10L, toWalletId, new BigDecimal(amount), null, KEY, 1L);
        ReflectionTestUtils.setField(t, "id", id);
        return t;
    }
}
