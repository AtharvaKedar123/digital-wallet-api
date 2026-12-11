package com.atharva.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class TransferIntegrationTest extends AbstractIntegrationTest {

    String alice;
    String bob;
    long aliceWallet;
    long bobWallet;

    @BeforeEach
    void setUp() {
        alice = registerUser("Alice");
        bob = registerUser("Bob");
        aliceWallet = createWallet(alice);
        bobWallet = createWallet(bob);
        topUp(alice, "500.00");
    }

    @Test
    void transferMovesMoneyAndWritesTheLedger() {
        ResponseEntity<JsonNode> response = transfer(alice, "pay-bob-0001", bobWallet, "120.50");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("false");
        assertThat(balance(alice)).isEqualByComparingTo("379.50");
        assertThat(balance(bob)).isEqualByComparingTo("120.50");

        JsonNode latest = get("/api/v1/wallets/me/transactions?size=5", alice).getBody().get("content").get(0);
        assertThat(latest.get("type").asText()).isEqualTo("DEBIT");
        assertThat(latest.get("amount").decimalValue()).isEqualByComparingTo("120.50");
        assertThat(latest.get("balanceAfter").decimalValue()).isEqualByComparingTo("379.50");

        long transferId = response.getBody().get("id").asLong();
        assertThat(get("/api/v1/transfers/" + transferId, bob).getStatusCode()).isEqualTo(HttpStatus.OK);
        String carol = registerUser("Carol");
        createWallet(carol);
        assertThat(get("/api/v1/transfers/" + transferId, carol).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void retryingWithTheSameKeyDoesNotPayTwice() {
        ResponseEntity<JsonNode> first = transfer(alice, "pay-bob-retry", bobWallet, "50.00");
        ResponseEntity<JsonNode> retry = transfer(alice, "pay-bob-retry", bobWallet, "50.00");

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(retry.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(retry.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true");
        assertThat(retry.getBody().get("id").asLong()).isEqualTo(first.getBody().get("id").asLong());
        assertThat(balance(alice)).isEqualByComparingTo("450.00");
        assertThat(balance(bob)).isEqualByComparingTo("50.00");
    }

    @Test
    void reusingAKeyForADifferentAmountReturns409() {
        transfer(alice, "pay-bob-reuse", bobWallet, "50.00");
        assertThat(transfer(alice, "pay-bob-reuse", bobWallet, "75.00").getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(balance(alice)).isEqualByComparingTo("450.00");
    }

    @Test
    void insufficientFundsReturns422AndChangesNothing() {
        ResponseEntity<JsonNode> response = transfer(alice, "too-much-0001", bobWallet, "500.01");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(balance(alice)).isEqualByComparingTo("500.00");
        assertThat(balance(bob)).isEqualByComparingTo("0.00");
    }

    @Test
    void invalidTransfersAreRejected() {
        assertThat(transfer(alice, "own-wallet-01", aliceWallet, "10.00").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(transfer(alice, "no-wallet-001", 999_999_999L, "10.00").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(transfer(alice, "negative-0001", bobWallet, "-5.00").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(transfer(alice, "bad key!", bobWallet, "5.00").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> noKey = post("/api/v1/transfers", alice,
                Map.of("toWalletId", bobWallet, "amount", 5), null);
        assertThat(noKey.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(noKey.getBody().get("message").asText()).contains("Idempotency-Key");
        assertThat(balance(alice)).isEqualByComparingTo("500.00");
    }
}
