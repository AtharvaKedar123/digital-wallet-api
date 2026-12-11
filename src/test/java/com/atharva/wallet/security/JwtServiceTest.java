package com.atharva.wallet.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import com.atharva.wallet.config.JwtProperties;
import com.atharva.wallet.security.JwtService.TokenType;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "dGVzdC1zZWNyZXQta2V5LWZvci11bml0LXRlc3RzLWF0LWxlYXN0LTI1Ni1iaXRz";
    private final AuthUser alice = new AuthUser(7L, "alice@example.com");

    private JwtService service(Duration accessTtl) {
        return new JwtService(new JwtProperties(SECRET, accessTtl, Duration.ofDays(7)));
    }

    @Test
    void accessTokenRoundTrips() {
        JwtService jwt = service(Duration.ofMinutes(15));
        String token = jwt.issue(alice, TokenType.ACCESS);
        assertThat(jwt.parse(token, TokenType.ACCESS)).contains(alice);
    }

    @Test
    void refreshTokenIsNotAcceptedAsAccessToken() {
        JwtService jwt = service(Duration.ofMinutes(15));
        String refresh = jwt.issue(alice, TokenType.REFRESH);
        assertThat(jwt.parse(refresh, TokenType.ACCESS)).isEmpty();
        assertThat(jwt.parse(refresh, TokenType.REFRESH)).contains(alice);
    }

    @Test
    void tamperedTokenIsRejected() {
        JwtService jwt = service(Duration.ofMinutes(15));
        String token = jwt.issue(alice, TokenType.ACCESS);
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("A") ? "BB" : "AA");
        assertThat(jwt.parse(tampered, TokenType.ACCESS)).isEmpty();
    }

    @Test
    void expiredTokenIsRejected() {
        JwtService jwt = service(Duration.ofSeconds(-5));
        String token = jwt.issue(alice, TokenType.ACCESS);
        assertThat(jwt.parse(token, TokenType.ACCESS)).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        assertThat(service(Duration.ofMinutes(15)).parse("not-a-jwt", TokenType.ACCESS)).isEmpty();
    }
}
