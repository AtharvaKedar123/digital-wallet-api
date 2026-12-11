package com.atharva.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class AuthIntegrationTest extends AbstractIntegrationTest {

    private final String email = "alice-" + UUID.randomUUID() + "@example.com";

    @Test
    void registerThenLoginReturnsTokensThatOpenProtectedEndpoints() {
        ResponseEntity<JsonNode> registered = post("/api/v1/auth/register", null,
                Map.of("email", email, "password", "s3cure-pass", "fullName", "Alice"), null);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> login = post("/api/v1/auth/login", null,
                Map.of("email", email.toUpperCase(), "password", "s3cure-pass"), null);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String token = login.getBody().get("accessToken").asText();

        assertThat(post("/api/v1/wallets", token, null, null).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(get("/api/v1/wallets/me", token).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void protectedEndpointWithoutTokenReturns401() {
        ResponseEntity<JsonNode> response = get("/api/v1/wallets/me", null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().get("message").asText()).contains("access token");
    }

    @Test
    void duplicateEmailReturns409() {
        Map<String, String> body = Map.of("email", email, "password", "s3cure-pass", "fullName", "Alice");
        post("/api/v1/auth/register", null, body, null);
        assertThat(post("/api/v1/auth/register", null, body, null).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void invalidRegistrationListsEachFieldError() {
        ResponseEntity<JsonNode> response = post("/api/v1/auth/register", null,
                Map.of("email", "not-an-email", "password", "short", "fullName", ""), null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("fieldErrors").fieldNames())
                .toIterable().containsExactlyInAnyOrder("email", "password", "fullName");
    }

    @Test
    void wrongPasswordReturns401() {
        post("/api/v1/auth/register", null, Map.of("email", email, "password", "s3cure-pass", "fullName", "Alice"), null);
        assertThat(post("/api/v1/auth/login", null, Map.of("email", email, "password", "wrong-pass"), null)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void refreshTokenGetsNewTokensButCannotCallTheApiDirectly() {
        JsonNode tokens = post("/api/v1/auth/register", null,
                Map.of("email", email, "password", "s3cure-pass", "fullName", "Alice"), null).getBody();
        String refreshToken = tokens.get("refreshToken").asText();

        assertThat(get("/api/v1/wallets/me", refreshToken).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<JsonNode> refreshed = post("/api/v1/auth/refresh", null, Map.of("refreshToken", refreshToken), null);
        assertThat(refreshed.getStatusCode()).isEqualTo(HttpStatus.OK);
        String newAccess = refreshed.getBody().get("accessToken").asText();
        assertThat(post("/api/v1/wallets", newAccess, null, null).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }
}
