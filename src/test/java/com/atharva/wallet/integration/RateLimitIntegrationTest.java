package com.atharva.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "wallet.rate-limit.requests-per-minute=3")
class RateLimitIntegrationTest extends AbstractIntegrationTest {

    @Test
    void fourthRequestInAMinuteIsRejectedWith429() {
        String token = registerUser("Dave");
        createWallet(token);                       // request 1
        get("/api/v1/wallets/me", token);          // request 2
        get("/api/v1/wallets/me", token);          // request 3

        ResponseEntity<JsonNode> limited = get("/api/v1/wallets/me", token);

        assertThat(limited.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(limited.getHeaders().getFirst("Retry-After")).isEqualTo("60");
    }

    @Test
    void limitIsPerUser() {
        String erin = registerUser("Erin");
        for (int i = 0; i < 4; i++) {
            get("/api/v1/wallets/me", erin);
        }
        String frank = registerUser("Frank");
        assertThat(post("/api/v1/wallets", frank, null, null).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }
}
