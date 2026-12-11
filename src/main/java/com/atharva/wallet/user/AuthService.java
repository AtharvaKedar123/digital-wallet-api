package com.atharva.wallet.user;

import java.util.Locale;

import com.atharva.wallet.common.ConflictException;
import com.atharva.wallet.common.InvalidCredentialsException;
import com.atharva.wallet.security.AuthUser;
import com.atharva.wallet.security.JwtService;
import com.atharva.wallet.security.JwtService.TokenType;
import com.atharva.wallet.user.AuthDtos.AuthResponse;
import com.atharva.wallet.user.AuthDtos.LoginRequest;
import com.atharva.wallet.user.AuthDtos.RegisterRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalise(request.email());
        if (users.existsByEmail(email)) {
            throw new ConflictException("An account with this email already exists");
        }
        User user = users.save(new User(email, passwordEncoder.encode(request.password()), request.fullName().trim()));
        return tokensFor(new AuthUser(user.getId(), user.getEmail()));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = users.findByEmail(normalise(request.email()))
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                // Same message for unknown email and wrong password, so attackers can't probe for accounts.
                .orElseThrow(() -> new InvalidCredentialsException("Invalid email or password"));
        return tokensFor(new AuthUser(user.getId(), user.getEmail()));
    }

    /** Exchanges a valid refresh token for a new access and refresh token pair. */
    public AuthResponse refresh(String refreshToken) {
        AuthUser user = jwtService.parse(refreshToken, TokenType.REFRESH)
                .orElseThrow(() -> new InvalidCredentialsException("Refresh token is invalid or expired"));
        return tokensFor(user);
    }

    private AuthResponse tokensFor(AuthUser user) {
        return new AuthResponse(
                jwtService.issue(user, TokenType.ACCESS),
                jwtService.issue(user, TokenType.REFRESH),
                "Bearer",
                jwtService.accessTokenTtl().toSeconds());
    }

    private static String normalise(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
