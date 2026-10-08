package com.szn.escrow.module.kyc.controller;

import com.szn.escrow.module.auth.security.CurrentUser;
import com.szn.escrow.module.auth.security.CustomUserDetails;
import com.szn.escrow.module.kyc.dto.KycResponse;
import com.szn.escrow.module.kyc.dto.ReviewKycRequest;
import com.szn.escrow.module.kyc.dto.SubmitKycRequest;
import com.szn.escrow.module.kyc.entity.SellerKyc;
import com.szn.escrow.module.kyc.repository.SellerKycRepository;
import com.szn.escrow.module.kyc.service.SellerKycService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.nio.file.Paths;

@RestController
@RequestMapping("/api/v1/kyc")
public class SellerKycController {

    private final SellerKycService kycService;
    private final SellerKycRepository kycRepository;

    public SellerKycController(SellerKycService kycService,
                               SellerKycRepository kycRepository) {
        this.kycService = kycService;
        this.kycRepository = kycRepository;
    }

    // Submit KYC to become a seller
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<KycResponse> submitKyc(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @ModelAttribute SubmitKycRequest request) {

        KycResponse response = kycService.submitKyc(currentUser.getId(), request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<KycResponse> getMyKyc(@CurrentUser CustomUserDetails currentUser) {
        return ResponseEntity.ok(kycService.getMyKyc(currentUser.getId()));
    }

    // Admin: list pending KYC submissions
    @GetMapping("/admin/pending")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Page<KycResponse>> getPendingKycs(
            @PageableDefault(size = 20) Pageable pageable) {

        return ResponseEntity.ok(kycService.getPendingKycsForAdmin(pageable));
    }

    // Admin: approve/reject KYC
    @PutMapping("/admin/{id}/review")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<KycResponse> reviewKyc(
            @PathVariable Long id,
            @Valid @RequestBody ReviewKycRequest request) {

        return ResponseEntity.ok(kycService.reviewKyc(id, request));
    }

    // Securely serve KYC documents — owner or admin only
    @GetMapping("/{id}/documents/{type}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resource> getDocument(
            @PathVariable Long id,
            @PathVariable String type,
            @CurrentUser CustomUserDetails currentUser) throws Exception {

        SellerKyc kyc = kycRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("KYC not found"));

        boolean isOwner = kyc.getUser().getId().equals(currentUser.getId());
        boolean isAdmin = currentUser.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        if (!isOwner && !isAdmin) {
            throw new AccessDeniedException("You cannot view this document.");
        }

        String relativePath = switch (type) {
            case "front" -> kyc.getIdFrontImageUrl();
            case "back" -> kyc.getIdBackImageUrl();
            case "selfie" -> kyc.getSelfieImageUrl();
            default -> throw new IllegalArgumentException("Unknown document type: " + type);
        };

        if (relativePath == null || !relativePath.startsWith("/uploads/kyc/")) {
            throw new IllegalArgumentException("Invalid document path");
        }

        // "/uploads/kyc/xyz.png" → "uploads/kyc/xyz.png" → absolute path
        Path filePath = Paths.get(relativePath.substring(1)).toAbsolutePath().normalize();
        Resource resource = new UrlResource(filePath.toUri());

        if (!resource.exists() || !resource.isReadable()) {
            throw new IllegalArgumentException("Document file not found on disk");
        }

        String name = resource.getFilename() == null
                ? ""
                : resource.getFilename().toLowerCase();
        MediaType mediaType = name.endsWith(".png")
                ? MediaType.IMAGE_PNG
                : name.endsWith(".webp")
                ? MediaType.parseMediaType("image/webp")
                : MediaType.IMAGE_JPEG;

        return ResponseEntity.ok().contentType(mediaType).body(resource);
    }
}