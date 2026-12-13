package com.briefready.service;

import com.briefready.dto.request.RequestEmailOtpRequest;
import com.briefready.dto.request.VerifyEmailOtpRequest;
import com.briefready.dto.response.AuthResponse;
import com.briefready.dto.response.OtpRequestResponse;
import com.briefready.dto.response.UserResponse;
import com.briefready.entity.AuthToken;
import com.briefready.entity.EmailOtpChallenge;
import com.briefready.entity.User;
import com.briefready.exception.AuthenticationFailedException;
import com.briefready.exception.TooManyRequestsException;
import com.briefready.repository.AuthTokenRepository;
import com.briefready.repository.EmailOtpChallengeRepository;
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
    private static final int OTP_BOUND = 1_000_000;
    private static final String OTP_REQUEST_MESSAGE = "If an account can be created or signed in with this email, a verification code has been sent.";
    private static final String OTP_INVALID_MESSAGE = "The verification code is invalid or expired. Request a new code and try again.";

    private final UserRepository userRepository;
    private final AuthTokenRepository authTokenRepository;
    private final EmailOtpChallengeRepository otpChallengeRepository;
    private final PasswordEncoder passwordEncoder;
    private final OtpEmailSender otpEmailSender;
    private final Duration tokenTtl;
    private final Duration otpTtl;
    private final Duration otpResendDelay;
    private final Duration otpRateWindow = Duration.ofHours(1);
    private final int otpMaxAttempts;
    private final int otpMaxSendsPerHour;

    public AuthService(
            UserRepository userRepository,
            AuthTokenRepository authTokenRepository,
            EmailOtpChallengeRepository otpChallengeRepository,
            PasswordEncoder passwordEncoder,
            OtpEmailSender otpEmailSender,
            @Value("${app.auth.token-ttl-days:30}") long tokenTtlDays,
            @Value("${app.auth.otp-ttl-minutes:5}") long otpTtlMinutes,
            @Value("${app.auth.otp-resend-seconds:60}") long otpResendSeconds,
            @Value("${app.auth.otp-max-attempts:5}") int otpMaxAttempts,
            @Value("${app.auth.otp-max-sends-per-hour:5}") int otpMaxSendsPerHour
    ) {
        this.userRepository = userRepository;
        this.authTokenRepository = authTokenRepository;
        this.otpChallengeRepository = otpChallengeRepository;
        this.passwordEncoder = passwordEncoder;
        this.otpEmailSender = otpEmailSender;
        this.tokenTtl = Duration.ofDays(Math.max(1, tokenTtlDays));
        this.otpTtl = Duration.ofMinutes(Math.max(1, otpTtlMinutes));
        this.otpResendDelay = Duration.ofSeconds(Math.max(1, otpResendSeconds));
        this.otpMaxAttempts = Math.max(1, otpMaxAttempts);
        this.otpMaxSendsPerHour = Math.max(1, otpMaxSendsPerHour);
    }

    @Transactional
    public OtpRequestResponse requestEmailOtp(RequestEmailOtpRequest request) {
        String email = normalizeEmail(request.email());
        Instant now = Instant.now();
        otpChallengeRepository.deleteByRateWindowStartedAtBefore(now.minus(otpRateWindow));
        EmailOtpChallenge challenge = otpChallengeRepository.findByEmailForUpdate(email)
                .orElseGet(() -> newChallenge(email, now));

        if (challenge.getId() != null) {
            if (challenge.getRateWindowStartedAt().plus(otpRateWindow).isBefore(now)) {
                challenge.setRateWindowStartedAt(now);
                challenge.setSendCount(0);
            }
            if (challenge.getSendCount() >= otpMaxSendsPerHour) {
                throw new TooManyRequestsException(
                        "Too many verification codes were requested. Try again later.");
            }
            if (challenge.getLastSentAt().plus(otpResendDelay).isAfter(now)) {
                throw new TooManyRequestsException(
                        "Please wait before requesting another verification code.");
            }
        }

        String code = String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(OTP_BOUND));
        challenge.setCodeHash(passwordEncoder.encode(code));
        challenge.setCreatedAt(now);
        challenge.setExpiresAt(now.plus(otpTtl));
        challenge.setLastSentAt(now);
        challenge.setFailedAttempts(0);
        challenge.setSendCount(challenge.getSendCount() + 1);
        otpChallengeRepository.save(challenge);

        otpEmailSender.send(email, code);
        return new OtpRequestResponse(OTP_REQUEST_MESSAGE);
    }

    @Transactional(noRollbackFor = AuthenticationFailedException.class)
    public AuthResponse verifyEmailOtp(VerifyEmailOtpRequest request) {
        String email = normalizeEmail(request.email());
        Instant now = Instant.now();
        EmailOtpChallenge challenge = otpChallengeRepository.findByEmailForUpdate(email)
                .orElseThrow(() -> new AuthenticationFailedException(OTP_INVALID_MESSAGE));

        if (!challenge.getExpiresAt().isAfter(now) || challenge.getFailedAttempts() >= otpMaxAttempts) {
            throw new AuthenticationFailedException(OTP_INVALID_MESSAGE);
        }
        if (!passwordEncoder.matches(request.code(), challenge.getCodeHash())) {
            challenge.setFailedAttempts(challenge.getFailedAttempts() + 1);
            otpChallengeRepository.save(challenge);
            throw new AuthenticationFailedException(OTP_INVALID_MESSAGE);
        }

        User user = userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            String displayName = request.displayName() == null ? "" : request.displayName().trim();
            if (displayName.length() < 2) {
                throw new AuthenticationFailedException(
                        "No account exists for this email. Switch to Create Account to continue.");
            }
            User newUser = new User();
            newUser.setEmail(email);
            newUser.setDisplayName(displayName);
            return userRepository.save(newUser);
        });

        otpChallengeRepository.delete(challenge);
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

    private static EmailOtpChallenge newChallenge(String email, Instant now) {
        EmailOtpChallenge challenge = new EmailOtpChallenge();
        challenge.setEmail(email);
        challenge.setCreatedAt(now);
        challenge.setLastSentAt(now);
        challenge.setRateWindowStartedAt(now);
        challenge.setSendCount(0);
        challenge.setFailedAttempts(0);
        return challenge;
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
