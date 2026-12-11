package com.atharva.wallet.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import com.atharva.wallet.common.InsufficientFundsException;
import org.junit.jupiter.api.Test;

class WalletTest {

    @Test
    void creditAndDebitAdjustTheBalance() {
        Wallet wallet = new Wallet(1L, "INR");
        wallet.credit(new BigDecimal("250.00"));
        wallet.debit(new BigDecimal("100.25"));
        assertThat(wallet.getBalance()).isEqualByComparingTo("149.75");
    }

    @Test
    void debitMoreThanBalanceIsRejectedAndBalanceIsUnchanged() {
        Wallet wallet = new Wallet(1L, "INR");
        wallet.credit(new BigDecimal("50.00"));

        assertThatThrownBy(() -> wallet.debit(new BigDecimal("50.01")))
                .isInstanceOf(InsufficientFundsException.class);
        assertThat(wallet.getBalance()).isEqualByComparingTo("50.00");
    }

    @Test
    void nonPositiveAmountsAreRejected() {
        Wallet wallet = new Wallet(1L, "INR");
        assertThatThrownBy(() -> wallet.credit(BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> wallet.debit(new BigDecimal("-1"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void amountsWithMoreThanTwoDecimalsAreRejected() {
        Wallet wallet = new Wallet(1L, "INR");
        assertThatThrownBy(() -> wallet.credit(new BigDecimal("1.005"))).isInstanceOf(ArithmeticException.class);
    }
}
