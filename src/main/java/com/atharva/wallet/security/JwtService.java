package com.atharva.wallet.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

import javax.crypto.SecretKey;

import com.atharva.wallet.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

/**
 * Issues and verifies signed JWTs. Access tokens are short-lived and sent on every request;
 * refresh tokens live longer and can only be used to obtain new tokens.
 */
@Service
public class JwtService {

    public enum TokenType { ACCESS, REFRESH }

    private static final String TYPE_CLAIM = "type";
    private static final String EMAIL_CLAIM = "email";

    private final SecretKey key;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;

    public JwtService(JwtProperties properties) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(properties.secret()));
        this.accessTokenTtl = properties.accessTokenTtl();
        this.refreshTokenTtl = properties.refreshTokenTtl();
    }

    public String issue(AuthUser user, TokenType type) {
        Instant now = Instant.now();
        Duration ttl = type == TokenType.ACCESS ? accessTokenTtl : refreshTokenTtl;
        return Jwts.builder()
                .subject(String.valueOf(user.id()))
                .claim(EMAIL_CLAIM, user.email())
                .claim(TYPE_CLAIM, type.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key)
                .compact();
    }

    /**
     * Verifies the signature, expiry and token type. Returns empty for any invalid token
     * rather than throwing, so callers decide how to respond.
     */
    public Optional<AuthUser> parse(String token, TokenType expectedType) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (!expectedType.name().equals(claims.get(TYPE_CLAIM, String.class))) {
                return Optional.empty();
            }
            return Optional.of(new AuthUser(Long.valueOf(claims.getSubject()), claims.get(EMAIL_CLAIM, String.class)));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public Duration accessTokenTtl() {
        return accessTokenTtl;
    }
}
