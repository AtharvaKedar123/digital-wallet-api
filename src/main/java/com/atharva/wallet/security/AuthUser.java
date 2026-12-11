package com.atharva.wallet.security;

/** The authenticated caller, taken from a verified access token. */
public record AuthUser(Long id, String email) {
}
