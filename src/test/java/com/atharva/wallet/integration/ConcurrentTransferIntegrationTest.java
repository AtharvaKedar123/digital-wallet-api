package com.atharva.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

import com.atharva.wallet.wallet.LedgerEntryRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Fires many transfers at the same wallet at the same moment. Without optimistic locking some
 * debits would overwrite each other and money would be created or lost.
 */
class ConcurrentTransferIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    LedgerEntryRepository ledger;

    @Test
    void parallelTransfersNeverCreateOrLoseMoney() throws Exception {
        String alice = registerUser("Alice");
        String bob = registerUser("Bob");
        long aliceWallet = createWallet(alice);
        long bobWallet = createWallet(bob);
        topUp(alice, "100.00");

        // 40 requests of 5.00 = 200.00 asked for, but only 100.00 exists.
        List<ResponseEntity<JsonNode>> responses = runConcurrently(40,
                i -> transfer(alice, "parallel-" + i + "-" + aliceWallet, bobWallet, "5.00"));

        long succeeded = responses.stream().filter(r -> r.getStatusCode() == HttpStatus.CREATED).count();
        assertThat(responses).allSatisfy(r -> assertThat(r.getStatusCode().value()).isIn(201, 409, 422));

        BigDecimal aliceBalance = balance(alice);
        BigDecimal bobBalance = balance(bob);
        assertThat(aliceBalance.signum()).isGreaterThanOrEqualTo(0);
        assertThat(aliceBalance.add(bobBalance)).isEqualByComparingTo("100.00");
        assertThat(bobBalance).isEqualByComparingTo(new BigDecimal("5.00").multiply(BigDecimal.valueOf(succeeded)));

        // The ledger reconciles exactly with the balances.
        assertThat(ledger.netAmount(aliceWallet)).isEqualByComparingTo(aliceBalance);
        assertThat(ledger.netAmount(bobWallet)).isEqualByComparingTo(bobBalance);
    }

    @Test
    void sameKeySentInParallelPaysExactlyOnce() throws Exception {
        String alice = registerUser("Alice");
        String bob = registerUser("Bob");
        createWallet(alice);
        long bobWallet = createWallet(bob);
        topUp(alice, "100.00");

        List<ResponseEntity<JsonNode>> responses = runConcurrently(10,
                i -> transfer(alice, "double-click-" + bobWallet, bobWallet, "30.00"));

        assertThat(responses).allSatisfy(r -> assertThat(r.getStatusCode().is2xxSuccessful()).isTrue());
        assertThat(responses.stream().map(r -> r.getBody().get("id").asLong()).distinct()).hasSize(1);
        assertThat(balance(alice)).isEqualByComparingTo("70.00");
        assertThat(balance(bob)).isEqualByComparingTo("30.00");
    }

    private static <T> List<T> runConcurrently(int count, IntFunction<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(count);
        CountDownLatch startGate = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int n = i;
                futures.add(pool.submit(() -> {
                    startGate.await();
                    return task.apply(n);
                }));
            }
            startGate.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
