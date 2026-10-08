package com.szn.escrow.module.wallet.service;

import com.szn.escrow.common.service.FileStorageService;
import com.szn.escrow.module.auth.entity.User;
import com.szn.escrow.module.auth.repository.UserRepository;
import com.szn.escrow.module.notification.service.NotificationService;
import com.szn.escrow.module.wallet.dto.*;
import com.szn.escrow.module.wallet.entity.TopUpRequest;
import com.szn.escrow.module.wallet.entity.TopUpRequest.TopUpStatus;
import com.szn.escrow.module.wallet.entity.Wallet;
import com.szn.escrow.module.wallet.entity.WithdrawalRequest;
import com.szn.escrow.module.wallet.entity.WithdrawalRequest.WithdrawalStatus;
import com.szn.escrow.module.wallet.repository.TopUpRequestRepository;
import com.szn.escrow.module.wallet.repository.WalletRepository;
import com.szn.escrow.module.wallet.repository.WithdrawalRequestRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.List;

@Slf4j
@Service
public class WalletService {

    private final WalletRepository walletRepository;
    private final TopUpRequestRepository topUpRepository;
    private final WithdrawalRequestRepository withdrawalRepository;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;
    private final NotificationService notificationService;

    public WalletService(
            WalletRepository walletRepository,
            TopUpRequestRepository topUpRepository,
            WithdrawalRequestRepository withdrawalRepository,
            UserRepository userRepository,
            FileStorageService fileStorageService,
            NotificationService notificationService) {
        this.walletRepository = walletRepository;
        this.topUpRepository = topUpRepository;
        this.withdrawalRepository = withdrawalRepository;
        this.userRepository = userRepository;
        this.fileStorageService = fileStorageService;
        this.notificationService = notificationService;
    }

    @Transactional
    public Wallet getOrCreateWallet(User user) {
        return walletRepository.findByUserId(user.getId())
                .orElseGet(() -> walletRepository.save(
                        Wallet.builder()
                                .user(user)
                                .availableBalance(BigDecimal.ZERO)
                                .frozenBalance(BigDecimal.ZERO)
                                .build()
                ));
    }

    @Transactional(readOnly = true)
    public WalletResponse getMyWallet(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        Wallet wallet = getOrCreateWallet(user);

        return WalletResponse.builder()
                .id(wallet.getId())
                .userId(userId)
                .availableBalance(wallet.getAvailableBalance())
                .frozenBalance(wallet.getFrozenBalance())
                .totalBalance(wallet.getAvailableBalance().add(wallet.getFrozenBalance()))
                .build();
    }

    @Transactional
    public TopUpResponse requestTopUp(Long userId, CreateTopUpRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        List<String> proofUrls = fileStorageService.storePaymentProofImages(List.of(request.getPaymentProof()));
        String proofUrl = proofUrls.get(0);
        String refCode = generateUniqueRefCode();

        TopUpRequest topUp = TopUpRequest.builder()
                .user(user)
                .refCode(refCode)
                .amount(request.getAmount())
                .paymentProvider(request.getPaymentProvider())
                .transactionId(request.getTransactionId())
                .paymentProofUrl(proofUrl)
                .status(TopUpStatus.PENDING)
                .build();

        TopUpRequest saved = topUpRepository.save(topUp);

        // Notify admins about the new top-up request
        try {
            notificationService.notifyAdmins(
                    "TOPUP_REQUEST",
                    "New top-up request",
                    user.getUsername() + " submitted a top-up of "
                            + formatMoney(saved.getAmount()) + " MMK (Ref: " + saved.getRefCode() + ").",
                    "/admin/wallet/topups"
            );
        } catch (Exception e) {
            log.warn("Failed to notify admins about top-up: {}", e.getMessage());
        }

        // Confirm to the user
        try {
            notificationService.create(
                    user.getId(),
                    "TOPUP_SUBMITTED",
                    "Top-up submitted",
                    "We received your top-up of " + formatMoney(saved.getAmount())
                            + " MMK. Awaiting admin approval.",
                    "/wallet/topups"
            );
        } catch (Exception e) {
            log.warn("Failed to notify user about top-up submission: {}", e.getMessage());
        }

        return mapToTopUpResponse(saved);
    }

    @Transactional
    public TopUpResponse reviewTopUp(Long topUpId, boolean approve, String rejectionReason) {
        TopUpRequest topUp = topUpRepository.findById(topUpId)
                .orElseThrow(() -> new IllegalArgumentException("Top-up request not found"));

        if (topUp.getStatus() != TopUpStatus.PENDING) {
            throw new IllegalStateException("Only pending top-up requests can be reviewed.");
        }

        if (approve) {
            topUp.setStatus(TopUpStatus.APPROVED);

            Wallet wallet = walletRepository.findByUserIdWithLock(topUp.getUser().getId())
                    .orElseGet(() -> getOrCreateWallet(topUp.getUser()));

            wallet.setAvailableBalance(wallet.getAvailableBalance().add(topUp.getAmount()));
            walletRepository.save(wallet);
        } else {
            if (rejectionReason == null || rejectionReason.isBlank()) {
                throw new IllegalArgumentException("Rejection reason is required.");
            }
            topUp.setStatus(TopUpStatus.REJECTED);
            topUp.setRejectionReason(rejectionReason);
        }

        TopUpRequest saved = topUpRepository.save(topUp);

        try {
            if (approve) {
                notificationService.create(
                        saved.getUser().getId(),
                        "TOPUP_APPROVED",
                        "Top-up approved",
                        formatMoney(saved.getAmount()) + " MMK has been added to your wallet.",
                        "/wallet"
                );
            } else {
                notificationService.create(
                        saved.getUser().getId(),
                        "TOPUP_REJECTED",
                        "Top-up rejected",
                        "Reason: " + saved.getRejectionReason(),
                        "/wallet/topups"
                );
            }
        } catch (Exception e) {
            log.warn("Failed to notify user about top-up review: {}", e.getMessage());
        }

        return mapToTopUpResponse(saved);
    }

    @Transactional
    public WithdrawalResponse requestWithdrawal(Long userId, CreateWithdrawalRequest request) {
        Wallet wallet = walletRepository.findByUserIdWithLock(userId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found"));

        if (wallet.getAvailableBalance().compareTo(request.getAmount()) < 0) {
            throw new IllegalArgumentException("Insufficient available balance for withdrawal.");
        }

        wallet.setAvailableBalance(wallet.getAvailableBalance().subtract(request.getAmount()));
        wallet.setFrozenBalance(wallet.getFrozenBalance().add(request.getAmount()));
        walletRepository.save(wallet);

        WithdrawalRequest withdrawal = WithdrawalRequest.builder()
                .user(wallet.getUser())
                .amount(request.getAmount())
                .paymentProvider(request.getPaymentProvider())
                .accountNumber(request.getAccountNumber())
                .accountName(request.getAccountName())
                .status(WithdrawalStatus.PENDING)
                .build();

        WithdrawalRequest saved = withdrawalRepository.save(withdrawal);

        // Notify admins about the new withdrawal request
        try {
            notificationService.notifyAdmins(
                    "WITHDRAWAL_REQUEST",
                    "New withdrawal request",
                    wallet.getUser().getUsername() + " requested a withdrawal of "
                            + formatMoney(saved.getAmount()) + " MMK.",
                    "/admin/wallet/withdrawals"
            );
        } catch (Exception e) {
            log.warn("Failed to notify admins about withdrawal: {}", e.getMessage());
        }

        // Confirm to the user
        try {
            notificationService.create(
                    wallet.getUser().getId(),
                    "WITHDRAWAL_SUBMITTED",
                    "Withdrawal submitted",
                    "We received your withdrawal of " + formatMoney(saved.getAmount())
                            + " MMK. Awaiting admin approval.",
                    "/wallet/withdrawals"
            );
        } catch (Exception e) {
            log.warn("Failed to notify user about withdrawal submission: {}", e.getMessage());
        }

        return mapToWithdrawalResponse(saved);
    }

    @Transactional
    public WithdrawalResponse reviewWithdrawal(
            Long withdrawalId,
            boolean approve,
            String adminRef,
            String rejectionReason,
            MultipartFile proofImage) {

        WithdrawalRequest withdrawal = withdrawalRepository.findById(withdrawalId)
                .orElseThrow(() -> new IllegalArgumentException("Withdrawal request not found"));

        if (withdrawal.getStatus() != WithdrawalStatus.PENDING) {
            throw new IllegalStateException("Only pending withdrawals can be reviewed.");
        }

        Wallet wallet = walletRepository.findByUserIdWithLock(withdrawal.getUser().getId())
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found"));

        if (approve) {
            if (proofImage == null || proofImage.isEmpty()) {
                throw new IllegalArgumentException("Transfer proof image is required to approve a withdrawal.");
            }

            List<String> urls = fileStorageService.storePaymentProofImages(List.of(proofImage));
            withdrawal.setAdminProofUrl(urls.get(0));
            withdrawal.setStatus(WithdrawalStatus.APPROVED);
            withdrawal.setAdminTransactionRef(adminRef);

            wallet.setFrozenBalance(wallet.getFrozenBalance().subtract(withdrawal.getAmount()));
        } else {
            if (rejectionReason == null || rejectionReason.isBlank()) {
                throw new IllegalArgumentException("Rejection reason is required.");
            }
            withdrawal.setStatus(WithdrawalStatus.REJECTED);
            withdrawal.setRejectionReason(rejectionReason);

            wallet.setFrozenBalance(wallet.getFrozenBalance().subtract(withdrawal.getAmount()));
            wallet.setAvailableBalance(wallet.getAvailableBalance().add(withdrawal.getAmount()));
        }

        walletRepository.save(wallet);
        WithdrawalRequest saved = withdrawalRepository.save(withdrawal);

        try {
            if (approve) {
                notificationService.create(
                        saved.getUser().getId(),
                        "WITHDRAWAL_APPROVED",
                        "Withdrawal approved",
                        formatMoney(saved.getAmount()) + " MMK has been sent to your account.",
                        "/wallet/withdrawals"
                );
            } else {
                notificationService.create(
                        saved.getUser().getId(),
                        "WITHDRAWAL_REJECTED",
                        "Withdrawal rejected",
                        "Reason: " + saved.getRejectionReason(),
                        "/wallet/withdrawals"
                );
            }
        } catch (Exception e) {
            log.warn("Failed to notify user about withdrawal review: {}", e.getMessage());
        }

        return mapToWithdrawalResponse(saved);
    }

    @Transactional(readOnly = true)
    public Page<TopUpResponse> getMyTopUps(Long userId, Pageable pageable) {
        return topUpRepository.findByUserId(userId, pageable).map(this::mapToTopUpResponse);
    }

    @Transactional(readOnly = true)
    public Page<WithdrawalResponse> getMyWithdrawals(Long userId, Pageable pageable) {
        return withdrawalRepository
                .findByUserId(userId, pageable)
                .map(this::mapToWithdrawalResponse);
    }

    @Transactional(readOnly = true)
    public Page<TopUpResponse> getPendingTopUpsForAdmin(Pageable pageable) {
        return topUpRepository.findByStatus(TopUpStatus.PENDING, pageable).map(this::mapToTopUpResponse);
    }

    @Transactional(readOnly = true)
    public Page<WithdrawalResponse> getPendingWithdrawalsForAdmin(Pageable pageable) {
        return withdrawalRepository.findByStatus(WithdrawalStatus.PENDING, pageable).map(this::mapToWithdrawalResponse);
    }

    private String generateUniqueRefCode() {
        SecureRandom random = new SecureRandom();
        String ref;
        do {
            int number = 1000 + random.nextInt(9000);
            ref = "REF-" + number;
        } while (topUpRepository.existsByRefCode(ref));
        return ref;
    }

    private String formatMoney(BigDecimal amount) {
        return String.format("%,.0f", amount);
    }

    @Transactional(readOnly = true)
    public BigDecimal getAvailableBalance(Long userId) {
        return walletRepository.findByUserId(userId)
                .map(Wallet::getAvailableBalance)
                .orElse(BigDecimal.ZERO);
    }

    @Transactional
    public void freezeFunds(Long userId, BigDecimal amount) {
        Wallet wallet = walletRepository.findByUserIdWithLock(userId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found for user ID: " + userId));

        if (wallet.getAvailableBalance().compareTo(amount) < 0) {
            throw new IllegalArgumentException("Insufficient available balance to freeze funds.");
        }

        wallet.setAvailableBalance(wallet.getAvailableBalance().subtract(amount));
        wallet.setFrozenBalance(wallet.getFrozenBalance().add(amount));

        walletRepository.save(wallet);
    }

    @Transactional
    public void unfreezeFunds(Long userId, BigDecimal amount) {
        Wallet wallet = walletRepository.findByUserIdWithLock(userId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found for user ID: " + userId));

        if (wallet.getFrozenBalance().compareTo(amount) < 0) {
            throw new IllegalArgumentException("Insufficient frozen balance to unfreeze.");
        }

        wallet.setFrozenBalance(wallet.getFrozenBalance().subtract(amount));
        wallet.setAvailableBalance(wallet.getAvailableBalance().add(amount));

        walletRepository.save(wallet);
    }

    @Transactional
    public void deductFrozenFunds(Long userId, BigDecimal amount) {
        Wallet wallet = walletRepository.findByUserIdWithLock(userId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found for user ID: " + userId));

        if (wallet.getFrozenBalance().compareTo(amount) < 0) {
            throw new IllegalArgumentException("Insufficient frozen balance to deduct settlement amount.");
        }

        wallet.setFrozenBalance(wallet.getFrozenBalance().subtract(amount));
        walletRepository.save(wallet);
    }

    @Transactional
    public void addAvailableBalance(Long userId, BigDecimal amount) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found with ID: " + userId));

        Wallet wallet = walletRepository.findByUserIdWithLock(userId)
                .orElseGet(() -> getOrCreateWallet(user));

        wallet.setAvailableBalance(wallet.getAvailableBalance().add(amount));
        walletRepository.save(wallet);
    }

    private TopUpResponse mapToTopUpResponse(TopUpRequest topUp) {
        return TopUpResponse.builder()
                .id(topUp.getId())
                .userId(topUp.getUser().getId())
                .refCode(topUp.getRefCode())
                .amount(topUp.getAmount())
                .paymentProvider(topUp.getPaymentProvider())
                .transactionId(topUp.getTransactionId())
                .paymentProofUrl(topUp.getPaymentProofUrl())
                .status(topUp.getStatus())
                .rejectionReason(topUp.getRejectionReason())
                .createdAt(topUp.getCreatedAt())
                .build();
    }

    private WithdrawalResponse mapToWithdrawalResponse(WithdrawalRequest withdrawal) {
        return WithdrawalResponse.builder()
                .id(withdrawal.getId())
                .userId(withdrawal.getUser().getId())
                .amount(withdrawal.getAmount())
                .paymentProvider(withdrawal.getPaymentProvider())
                .accountNumber(withdrawal.getAccountNumber())
                .accountName(withdrawal.getAccountName())
                .status(withdrawal.getStatus())
                .adminTransactionRef(withdrawal.getAdminTransactionRef())
                .rejectionReason(withdrawal.getRejectionReason())
                .adminProofUrl(withdrawal.getAdminProofUrl())
                .createdAt(withdrawal.getCreatedAt())
                .build();
    }
}