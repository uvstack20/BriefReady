package com.briefready.service;

import com.briefready.dto.request.LoginRequest;
import com.briefready.dto.request.RegisterRequest;
import com.briefready.dto.response.AuthResponse;
import com.briefready.dto.response.UserResponse;
import com.briefready.entity.AuthToken;
import com.briefready.entity.User;
import com.briefready.exception.AuthenticationFailedException;
import com.briefready.exception.EmailAlreadyRegisteredException;
import com.briefready.repository.AuthTokenRepository;
import com.briefready.repository.UserRepository;
import com.briefready.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32;

    private final UserRepository userRepository;
    private final AuthTokenRepository authTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final Duration tokenTtl;

    public AuthService(
            UserRepository userRepository,
            AuthTokenRepository authTokenRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.auth.token-ttl-days:30}") long tokenTtlDays
    ) {
        this.userRepository = userRepository;
        this.authTokenRepository = authTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenTtl = Duration.ofDays(Math.max(1, tokenTtlDays));
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new EmailAlreadyRegisteredException("An account with this email already exists. Try signing in instead.");
        }

        User user = new User();
        user.setEmail(email);
        user.setDisplayName(request.displayName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));

        User saved = userRepository.save(user);
        return issueToken(saved);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(normalizeEmail(request.email()))
                .orElseThrow(() -> new AuthenticationFailedException("Incorrect email or password."));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new AuthenticationFailedException("Incorrect email or password.");
        }
        return issueToken(user);
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        authTokenRepository.findByTokenHash(hash(rawToken)).ifPresent(authTokenRepository::delete);
    }

    @Transactional(readOnly = true)
    public Optional<UserPrincipal> resolvePrincipal(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        return authTokenRepository.findByTokenHash(hash(rawToken))
                .filter(token -> token.getExpiresAt().isAfter(now))
                .map(token -> {
                    User user = token.getUser();
                    return new UserPrincipal(user.getId(), user.getEmail(), user.getDisplayName());
                });
    }

    @Transactional(readOnly = true)
    public UserResponse currentUser(UserPrincipal principal) {
        User user = userRepository.findById(principal.id())
                .orElseThrow(() -> new AuthenticationFailedException("Your account no longer exists. Please sign in again."));
        return UserResponse.from(user);
    }

    private AuthResponse issueToken(User user) {
        Instant now = Instant.now();
        // Opportunistic cleanup keeps the token table small without a scheduler.
        authTokenRepository.deleteByExpiresAtBefore(now);

        byte[] randomBytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

        AuthToken token = new AuthToken();
        token.setUser(user);
        token.setTokenHash(hash(rawToken));
        token.setCreatedAt(now);
        token.setExpiresAt(now.plus(tokenTtl));
        authTokenRepository.save(token);

        return new AuthResponse(rawToken, token.getExpiresAt(), UserResponse.from(user));
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String hash(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
