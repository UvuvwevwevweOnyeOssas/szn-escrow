package com.szn.escrow.module.auth.service;

import com.szn.escrow.common.dto.AuthResponse;
import com.szn.escrow.module.auth.dto.ActivateAccountRequest;
import com.szn.escrow.module.auth.dto.LoginRequest;
import com.szn.escrow.module.auth.dto.RefreshTokenRequest;
import com.szn.escrow.module.auth.dto.RegisterRequest;
import com.szn.escrow.module.auth.entity.RefreshToken;
import com.szn.escrow.module.auth.entity.Role;
import com.szn.escrow.module.auth.entity.User;
import com.szn.escrow.module.auth.repository.RefreshTokenRepository;
import com.szn.escrow.module.auth.repository.UserRepository;
import com.szn.escrow.module.auth.security.JwtTokenProvider;
import com.szn.escrow.module.wallet.entity.Wallet;
import com.szn.escrow.module.wallet.repository.WalletRepository;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final WalletRepository walletRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final RefreshTokenService refreshTokenService;
    private final JavaMailSender mailSender;

    public AuthService(UserRepository userRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       WalletRepository walletRepository,
                       PasswordEncoder passwordEncoder,
                       JwtTokenProvider tokenProvider,
                       RefreshTokenService refreshTokenService,
                       JavaMailSender mailSender) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.walletRepository = walletRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
        this.refreshTokenService = refreshTokenService;
        this.mailSender = mailSender;
    }

    @Transactional
    public void registerNewUser(RegisterRequest request) {
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new IllegalArgumentException("Username is already taken.");
        }
        if (userRepository.existsByPhoneNumber(request.getPhoneNumber())) {
            throw new IllegalArgumentException("Phone number is already registered.");
        }
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new IllegalArgumentException("Email is already registered.");
        }

        String rawActivationCode = String.valueOf(100_000 + new SecureRandom().nextInt(900_000));

        User user = User.builder()
                .username(request.getUsername())
                .phoneNumber(request.getPhoneNumber())
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .role(Role.ROLE_BUYER)
                .status("UNVERIFIED")
                .activationCode(passwordEncoder.encode(rawActivationCode))
                .activationCodeExpiresAt(LocalDateTime.now().plusMinutes(10))
                .build();

        userRepository.save(user);
        sendEmailActivationCode(request.getEmail(), rawActivationCode);
    }

    @Transactional
    public void activateUserAccount(ActivateAccountRequest request) {
        User user = userRepository.findByEmailOrPhoneNumber(request.getEmailOrPhone(), request.getEmailOrPhone())
                .orElseThrow(() -> new IllegalArgumentException("User account not found."));

        if ("ACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new IllegalArgumentException("Account is already activated. Please log in.");
        }

        if (user.getActivationCodeExpiresAt() == null || user.getActivationCodeExpiresAt().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("Activation code has expired. Please request a new code.");
        }

        if (user.getActivationCode() == null || !passwordEncoder.matches(request.getActivationCode(), user.getActivationCode())) {
            throw new IllegalArgumentException("Invalid activation code.");
        }

        user.setStatus("ACTIVE");
        user.setActivationCode(null);
        user.setActivationCodeExpiresAt(null);
        User activatedUser = userRepository.save(user);

        if (!walletRepository.existsByUserId(activatedUser.getId())) {
            Wallet wallet = Wallet.builder()
                    .user(activatedUser)
                    .availableBalance(BigDecimal.ZERO)
                    .frozenBalance(BigDecimal.ZERO)
                    .build();
            walletRepository.save(wallet);
        }
    }

    @Transactional
    public void resendActivationCode(String emailOrPhone) {
        User user = userRepository.findByEmailOrPhoneNumber(emailOrPhone, emailOrPhone)
                .orElseThrow(() -> new IllegalArgumentException("User account not found."));

        if ("ACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new IllegalArgumentException("Account is already activated. Please log in.");
        }

        String rawActivationCode = String.valueOf(100_000 + new SecureRandom().nextInt(900_000));

        user.setActivationCode(passwordEncoder.encode(rawActivationCode));
        user.setActivationCodeExpiresAt(LocalDateTime.now().plusMinutes(10));
        userRepository.save(user);

        sendEmailActivationCode(user.getEmail(), rawActivationCode);
    }

    @Transactional
    public AuthResponse loginWithCredentials(LoginRequest request) {
        String identifier = request.getPhoneNumberOrUsername();

        User user = userRepository.findByEmailOrPhoneNumber(identifier, identifier)
                .orElseGet(() -> userRepository.findByUsername(identifier)
                        .orElseThrow(() -> new IllegalArgumentException("Invalid credentials.")));

        if ("UNVERIFIED".equalsIgnoreCase(user.getStatus())) {
            throw new IllegalArgumentException("Account is not activated yet. Please verify your email activation code first.");
        }

        if ("BANNED".equalsIgnoreCase(user.getStatus()) || "SUSPENDED".equalsIgnoreCase(user.getStatus())) {
            throw new IllegalArgumentException("Account is suspended or banned. Please contact platform support.");
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Invalid credentials.");
        }

        String jwt = tokenProvider.generateToken(user);
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(user.getId());

        return new AuthResponse(jwt, refreshToken.getToken(), "Bearer", user.getId(), user.getPhoneNumber(), user.getRole().name());
    }

    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenRepository.findByToken(refreshToken)
                    .ifPresent(refreshTokenRepository::delete);
        }
    }

    @Transactional
    public AuthResponse refreshAccessToken(RefreshTokenRequest request) {
        return refreshTokenRepository.findByToken(request.getRefreshToken())
                .map(refreshTokenService::verifyExpiration)
                .map(refreshToken -> {
                    RefreshToken rotatedToken = refreshTokenService.rotateRefreshToken(refreshToken);
                    String newAccessToken = tokenProvider.generateToken(rotatedToken.getUser());
                    User user = rotatedToken.getUser();
                    return new AuthResponse(newAccessToken, rotatedToken.getToken(), "Bearer", user.getId(), user.getPhoneNumber(), user.getRole().name());
                })
                .orElseThrow(() -> new IllegalArgumentException("Invalid refresh token."));
    }

    private void sendEmailActivationCode(String toEmail, String code) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(toEmail);
            message.setSubject("SZN Escrow - Account Activation Code");
            message.setText("Welcome to SZN Escrow!\n\nYour 6-digit account activation code is: " + code + "\n\nThis code expires in 10 minutes.");
            mailSender.send(message);
            System.out.println(">>> Activation code successfully emailed to: " + toEmail);
        } catch (Exception ex) {
            System.err.println("Failed to send activation email: " + ex.getMessage());
            System.out.println(">>> [FALLBACK CONSOLE CODE]: " + code + " for: " + toEmail);
        }
    }

    @Transactional
    public void createAdminIfNotExists(String username, String email, String phoneNumber, String rawPassword) {
        if (userRepository.findByUsername(username).isEmpty()) {
            User admin = User.builder()
                    .username(username)
                    .email(email)
                    .phoneNumber(phoneNumber)
                    .passwordHash(passwordEncoder.encode(rawPassword))
                    .role(Role.ROLE_ADMIN)
                    .status("ACTIVE")
                    .build();

            User savedAdmin = userRepository.save(admin);

            if (!walletRepository.existsByUserId(savedAdmin.getId())) {
                Wallet wallet = Wallet.builder()
                        .user(savedAdmin)
                        .availableBalance(BigDecimal.ZERO)
                        .frozenBalance(BigDecimal.ZERO)
                        .build();
                walletRepository.save(wallet);
            }
            System.out.println(">>> Initial Admin user created: " + username);
        }
    }
}