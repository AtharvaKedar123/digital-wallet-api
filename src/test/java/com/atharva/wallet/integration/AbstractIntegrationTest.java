package com.atharva.wallet.integration;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Starts the whole application on a random port against real PostgreSQL and Redis.
 *
 * <p>By default both run in Docker via Testcontainers (this is what CI does). If you already have
 * them running locally, e.g. with {@code docker compose up -d postgres redis}, set
 * {@code USE_LOCAL_SERVICES=true} to skip the containers and use the DB_* / REDIS_* settings.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "wallet.rate-limit.requests-per-minute=100000")
public abstract class AbstractIntegrationTest {

    private static final boolean USE_LOCAL_SERVICES = Boolean.parseBoolean(System.getenv("USE_LOCAL_SERVICES"));

    static final PostgreSQLContainer<?> POSTGRES;
    static final GenericContainer<?> REDIS;

    static {
        if (USE_LOCAL_SERVICES) {
            POSTGRES = null;
            REDIS = null;
        } else {
            // Started once and shared by every test class (the "singleton container" pattern).
            POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
            REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
            POSTGRES.start();
            REDIS.start();
        }
    }

    @DynamicPropertySource
    static void connectionProperties(DynamicPropertyRegistry registry) {
        if (!USE_LOCAL_SERVICES) {
            registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
            registry.add("spring.datasource.username", POSTGRES::getUsername);
            registry.add("spring.datasource.password", POSTGRES::getPassword);
            registry.add("spring.data.redis.host", REDIS::getHost);
            registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        }
    }

    @Autowired
    protected TestRestTemplate rest;

    /** Registers a new user with a unique email and returns their access token. */
    protected String registerUser(String name) {
        String email = name.toLowerCase() + "-" + UUID.randomUUID() + "@example.com";
        ResponseEntity<JsonNode> response = post("/api/v1/auth/register", null,
                Map.of("email", email, "password", "s3cure-pass", "fullName", name), null);
        return response.getBody().get("accessToken").asText();
    }

    protected long createWallet(String token) {
        return post("/api/v1/wallets", token, null, null).getBody().get("id").asLong();
    }

    protected void topUp(String token, String amount) {
        post("/api/v1/wallets/me/top-up", token, Map.of("amount", new BigDecimal(amount)), null);
    }

    protected BigDecimal balance(String token) {
        return new BigDecimal(get("/api/v1/wallets/me", token).getBody().get("balance").asText());
    }

    protected ResponseEntity<JsonNode> transfer(String token, String key, long toWalletId, String amount) {
        return post("/api/v1/transfers", token, Map.of("toWalletId", toWalletId, "amount", new BigDecimal(amount)), key);
    }

    protected ResponseEntity<JsonNode> post(String path, String token, Object body, String idempotencyKey) {
        HttpHeaders headers = headers(token);
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }

    protected ResponseEntity<JsonNode> get(String path, String token) {
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers(token)), JsonNode.class);
    }

    private static HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return headers;
    }
}
