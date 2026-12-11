package com.atharva.wallet.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT settings. {@code secret} is a Base64-encoded key of at least 256 bits; override it with
 * the JWT_SECRET environment variable outside local development.
 */
@ConfigurationProperties(prefix = "jwt")
public record JwtProperties(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {
}
