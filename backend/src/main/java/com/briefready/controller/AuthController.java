package com.briefready.controller;

import com.briefready.dto.request.RequestEmailOtpRequest;
import com.briefready.dto.request.VerifyEmailOtpRequest;
import com.briefready.dto.response.AuthResponse;
import com.briefready.dto.response.OtpRequestResponse;
import com.briefready.dto.response.UserResponse;
import com.briefready.exception.AuthenticationFailedException;
import com.briefready.security.UserPrincipal;
import com.briefready.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final String BEARER_PREFIX = "Bearer ";

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public OtpRequestResponse requestEmailOtp(@Valid @RequestBody RequestEmailOtpRequest request) {
        return authService.requestEmailOtp(request);
    }

    @PostMapping("/otp/verify")
    public AuthResponse verifyEmailOtp(@Valid @RequestBody VerifyEmailOtpRequest request) {
        return authService.verifyEmailOtp(request);
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null) {
            throw new AuthenticationFailedException("Authentication required");
        }
        return authService.currentUser(principal);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        authService.logout(extractBearer(authorization));
    }

    private static String extractBearer(String authorization) {
        if (authorization == null) {
            return null;
        }
        if (authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return authorization.substring(BEARER_PREFIX.length()).trim();
        }
        return authorization.trim();
    }
}
