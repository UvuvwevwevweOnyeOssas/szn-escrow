package com.szn.escrow.module.kyc.service;

import com.szn.escrow.common.service.FileStorageService;
import com.szn.escrow.module.auth.entity.Role;
import com.szn.escrow.module.auth.entity.User;
import com.szn.escrow.module.auth.repository.UserRepository;
import com.szn.escrow.module.kyc.dto.KycResponse;
import com.szn.escrow.module.kyc.dto.ReviewKycRequest;
import com.szn.escrow.module.kyc.dto.SubmitKycRequest;
import com.szn.escrow.module.kyc.entity.SellerKyc;
import com.szn.escrow.module.kyc.entity.SellerKyc.KycStatus;
import com.szn.escrow.module.kyc.repository.SellerKycRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class SellerKycService {

    private final SellerKycRepository kycRepository;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;

    public SellerKycService(
            SellerKycRepository kycRepository,
            UserRepository userRepository,
            FileStorageService fileStorageService) {
        this.kycRepository = kycRepository;
        this.userRepository = userRepository;
        this.fileStorageService = fileStorageService;
    }

    @Transactional
    public KycResponse submitKyc(Long userId, SubmitKycRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found with ID: " + userId));

        Optional<SellerKyc> existingKycOpt = kycRepository.findByUserId(userId);
        if (existingKycOpt.isPresent()) {
            SellerKyc existing = existingKycOpt.get();
            if (existing.getStatus() == KycStatus.APPROVED) {
                throw new IllegalStateException("Your KYC verification is already approved.");
            }
            if (existing.getStatus() == KycStatus.PENDING) {
                throw new IllegalStateException("Your KYC verification is currently pending review.");
            }
        }

        if (request.getIdBackImage() == null || request.getIdBackImage().isEmpty()) {
            throw new IllegalArgumentException("ID back image is required.");
        }

        List<String> frontUrls = fileStorageService.storeKycImages(List.of(request.getIdFrontImage()));
        String frontUrl = frontUrls.get(0);

        List<String> backUrls = fileStorageService.storeKycImages(List.of(request.getIdBackImage()));
        String backUrl = backUrls.get(0);

        List<String> selfieUrls = fileStorageService.storeKycImages(List.of(request.getSelfieImage()));
        String selfieUrl = selfieUrls.get(0);

        SellerKyc kyc = existingKycOpt.orElseGet(() -> SellerKyc.builder().user(user).build());
        kyc.setFullName(request.getFullName());
        kyc.setIdNumber(request.getIdNumber());
        kyc.setIdFrontImageUrl(frontUrl);
        kyc.setIdBackImageUrl(backUrl);
        kyc.setSelfieImageUrl(selfieUrl);
        kyc.setStatus(KycStatus.PENDING);
        kyc.setRejectionReason(null);

        return mapToResponse(kycRepository.save(kyc));
    }

    @Transactional(readOnly = true)
    public KycResponse getMyKyc(Long userId) {
        SellerKyc kyc = kycRepository.findByUserId(userId)
                .orElseThrow(() -> new IllegalArgumentException("No KYC submission found for this user."));
        return mapToResponse(kyc);
    }

    @Transactional(readOnly = true)
    public Page<KycResponse> getPendingKycsForAdmin(Pageable pageable) {
        return kycRepository.findByStatus(KycStatus.PENDING, pageable)
                .map(this::mapToResponse);
    }

    @Transactional
    public KycResponse reviewKyc(Long kycId, ReviewKycRequest request) {
        SellerKyc kyc = kycRepository.findById(kycId)
                .orElseThrow(() -> new IllegalArgumentException("KYC record not found with ID: " + kycId));

        if (kyc.getStatus() != KycStatus.PENDING) {
            throw new IllegalStateException("Only pending KYC requests can be reviewed.");
        }

        if (request.getApprove()) {
            kyc.setStatus(KycStatus.APPROVED);
            kyc.setRejectionReason(null);

            User user = kyc.getUser();
            if (user.getRole() == Role.ROLE_BUYER) {
                user.setRole(Role.ROLE_SELLER);
                userRepository.save(user);
            }
        } else {
            if (request.getRejectionReason() == null || request.getRejectionReason().isBlank()) {
                throw new IllegalArgumentException("A rejection reason is required when rejecting KYC.");
            }
            kyc.setStatus(KycStatus.REJECTED);
            kyc.setRejectionReason(request.getRejectionReason());
        }

        return mapToResponse(kycRepository.save(kyc));
    }

    private KycResponse mapToResponse(SellerKyc kyc) {
        return KycResponse.builder()
                .id(kyc.getId())
                .userId(kyc.getUser().getId())
                .username(kyc.getUser().getUsername())
                .fullName(kyc.getFullName())
                .idNumber(kyc.getIdNumber())
                .idFrontImageUrl(kyc.getIdFrontImageUrl())
                .idBackImageUrl(kyc.getIdBackImageUrl())
                .selfieImageUrl(kyc.getSelfieImageUrl())
                .status(kyc.getStatus())
                .rejectionReason(kyc.getRejectionReason())
                .createdAt(kyc.getCreatedAt())
                .updatedAt(kyc.getUpdatedAt())
                .build();
    }
}