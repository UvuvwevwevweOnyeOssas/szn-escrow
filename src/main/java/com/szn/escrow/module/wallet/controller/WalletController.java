package com.szn.escrow.module.wallet.controller;

import com.szn.escrow.module.auth.security.CurrentUser;
import com.szn.escrow.module.auth.security.CustomUserDetails;
import com.szn.escrow.module.wallet.dto.*;
import com.szn.escrow.module.wallet.entity.TopUpRequest;
import com.szn.escrow.module.wallet.entity.WithdrawalRequest;
import com.szn.escrow.module.wallet.repository.TopUpRequestRepository;
import com.szn.escrow.module.wallet.repository.WithdrawalRequestRepository;
import com.szn.escrow.module.wallet.service.WalletService;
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
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.nio.file.Paths;

@RestController
@RequestMapping("/api/v1/wallet")
public class WalletController {

    private final WalletService walletService;
    private final TopUpRequestRepository topUpRepository;
    private final WithdrawalRequestRepository withdrawalRepository;

    public WalletController(WalletService walletService,
                            TopUpRequestRepository topUpRepository,
                            WithdrawalRequestRepository withdrawalRepository) {
        this.walletService = walletService;
        this.topUpRepository = topUpRepository;
        this.withdrawalRepository = withdrawalRepository;
    }

    // ---- existing endpoints unchanged ----

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<WalletResponse> getMyWallet(@CurrentUser CustomUserDetails currentUser) {
        return ResponseEntity.ok(walletService.getMyWallet(currentUser.getId()));
    }

    @PostMapping(value = "/topup", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TopUpResponse> requestTopUp(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @ModelAttribute CreateTopUpRequest request) {
        return ResponseEntity.ok(walletService.requestTopUp(currentUser.getId(), request));
    }

    @GetMapping("/topup/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Page<TopUpResponse>> getMyTopUps(
            @CurrentUser CustomUserDetails currentUser,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(walletService.getMyTopUps(currentUser.getId(), pageable));
    }

    @GetMapping("/withdraw/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Page<WithdrawalResponse>> getMyWithdrawals(
            @CurrentUser CustomUserDetails currentUser,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(walletService.getMyWithdrawals(currentUser.getId(), pageable));
    }

    @PostMapping("/withdraw")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<WithdrawalResponse> requestWithdrawal(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody CreateWithdrawalRequest request) {
        return ResponseEntity.ok(walletService.requestWithdrawal(currentUser.getId(), request));
    }

    // ---- admin endpoints unchanged ----

    @GetMapping("/admin/topup/pending")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Page<TopUpResponse>> getPendingTopUps(
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(walletService.getPendingTopUpsForAdmin(pageable));
    }

    @PutMapping("/admin/topup/{id}/review")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<TopUpResponse> reviewTopUp(
            @PathVariable Long id,
            @RequestParam boolean approve,
            @RequestParam(required = false) String rejectionReason) {
        return ResponseEntity.ok(walletService.reviewTopUp(id, approve, rejectionReason));
    }

    @GetMapping("/admin/withdraw/pending")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Page<WithdrawalResponse>> getPendingWithdrawals(
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(walletService.getPendingWithdrawalsForAdmin(pageable));
    }

    @PutMapping(
            value = "/admin/withdraw/{id}/review",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<WithdrawalResponse> reviewWithdrawal(
            @PathVariable Long id,
            @RequestParam boolean approve,
            @RequestParam(required = false) String adminRef,
            @RequestParam(required = false) String rejectionReason,
            @RequestParam(required = false) MultipartFile proofImage) {

        return ResponseEntity.ok(
                walletService.reviewWithdrawal(id, approve, adminRef, rejectionReason, proofImage)
        );
    }


    // ---------- NEW: secure payment proof endpoint ----------


    @GetMapping("/withdraw/{id}/proof")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resource> getWithdrawalProof(
            @PathVariable Long id,
            @CurrentUser CustomUserDetails currentUser) throws Exception {

        WithdrawalRequest withdrawal = withdrawalRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Withdrawal not found"));

        boolean isOwner = withdrawal.getUser().getId().equals(currentUser.getId());
        boolean isAdmin = currentUser.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        if (!isOwner && !isAdmin) {
            throw new AccessDeniedException("You cannot view this proof.");
        }

        String relativePath = withdrawal.getAdminProofUrl();
        if (relativePath == null || relativePath.isBlank()) {
            throw new IllegalArgumentException("No proof file");
        }

        String stripped = relativePath.startsWith("/") ? relativePath.substring(1) : relativePath;
        Path filePath = Paths.get(stripped).toAbsolutePath().normalize();
        Resource resource = new UrlResource(filePath.toUri());

        if (!resource.exists() || !resource.isReadable()) {
            throw new IllegalArgumentException("File not found on disk");
        }

        String name = resource.getFilename() == null ? "" : resource.getFilename().toLowerCase();
        MediaType mediaType = name.endsWith(".png")
                ? MediaType.IMAGE_PNG
                : name.endsWith(".webp")
                ? MediaType.parseMediaType("image/webp")
                : MediaType.IMAGE_JPEG;

        return ResponseEntity.ok().contentType(mediaType).body(resource);
    }

    @GetMapping("/topup/{id}/proof")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resource> getTopUpProof(
            @PathVariable Long id,
            @CurrentUser CustomUserDetails currentUser) throws Exception {

        TopUpRequest topUp = topUpRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Top-up not found"));

        boolean isOwner = topUp.getUser().getId().equals(currentUser.getId());
        boolean isAdmin = currentUser.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        if (!isOwner && !isAdmin) {
            throw new AccessDeniedException("You cannot view this proof.");
        }

        String relativePath = topUp.getPaymentProofUrl();
        if (relativePath == null || relativePath.isBlank()) {
            throw new IllegalArgumentException("No proof file");
        }

        // Support both old "/uploads/kyc/..." (legacy) and new "/uploads/proofs/..."
        String stripped = relativePath.startsWith("/")
                ? relativePath.substring(1)
                : relativePath;
        Path filePath = Paths.get(stripped).toAbsolutePath().normalize();
        Resource resource = new UrlResource(filePath.toUri());

        if (!resource.exists() || !resource.isReadable()) {
            throw new IllegalArgumentException("File not found on disk");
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