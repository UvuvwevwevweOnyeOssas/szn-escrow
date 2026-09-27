package com.szn.escrow.module.auth.controller;

import com.szn.escrow.common.dto.AuthResponse;
import com.szn.escrow.module.auth.dto.*;
import com.szn.escrow.module.auth.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<String> registerUser(@Valid @RequestBody RegisterRequest request) {
        authService.registerNewUser(request);
        return ResponseEntity.ok("Registration successful. An activation code has been sent to your email.");
    }

    @PostMapping("/activate")
    public ResponseEntity<String> activateAccount(@Valid @RequestBody ActivateAccountRequest request) {
        authService.activateUserAccount(request);
        return ResponseEntity.ok("Account activated successfully. You can now log in.");
    }

    @PostMapping("/resend-code")
    public ResponseEntity<String> resendActivationCode(@Valid @RequestBody ResendCodeRequest request) {
        authService.resendActivationCode(request.getEmailOrPhone());
        return ResponseEntity.ok("A new activation code has been sent to your registered email.");
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.loginWithCredentials(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/refresh-token")
    public ResponseEntity<AuthResponse> refreshToken(@Valid @RequestBody RefreshTokenRequest request) {
        AuthResponse response = authService.refreshAccessToken(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(@RequestBody(required = false) RefreshTokenRequest request) {
        if (request != null && request.getRefreshToken() != null) {
            authService.logout(request.getRefreshToken());
        }
        return ResponseEntity.ok().body(Map.of("message", "Logged out successfully"));
    }
}