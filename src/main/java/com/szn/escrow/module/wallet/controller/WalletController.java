package com.szn.escrow.module.wallet.controller;

import com.szn.escrow.module.auth.security.CurrentUser;
import com.szn.escrow.module.auth.security.CustomUserDetails;
import com.szn.escrow.module.wallet.dto.*;
import com.szn.escrow.module.wallet.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/wallet")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    // user user wallet amount
    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<WalletResponse> getMyWallet(@CurrentUser CustomUserDetails currentUser) {
        return ResponseEntity.ok(walletService.getMyWallet(currentUser.getId()));
    }

    //user fill his topup (deposit request)
    @PostMapping(value = "/topup", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<TopUpResponse> requestTopUp(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @ModelAttribute CreateTopUpRequest request) {

        return ResponseEntity.ok(walletService.requestTopUp(currentUser.getId(), request));
    }

    //user got his filled topup
    @GetMapping("/topup/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Page<TopUpResponse>> getMyTopUps(
            @CurrentUser CustomUserDetails currentUser,
            @PageableDefault(size = 20) Pageable pageable) {

        return ResponseEntity.ok(walletService.getMyTopUps(currentUser.getId(), pageable));
    }

    //user request withdrawal (cash out)
    @PostMapping("/withdraw")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<WithdrawalResponse> requestWithdrawal(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody CreateWithdrawalRequest request) {

        return ResponseEntity.ok(walletService.requestWithdrawal(currentUser.getId(), request));
    }

    // --- ADMIN ENDPOINTS ---

    @GetMapping("/admin/topup/pending")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Page<TopUpResponse>> getPendingTopUps(
            @PageableDefault(size = 20) Pageable pageable) {

        return ResponseEntity.ok(walletService.getPendingTopUpsForAdmin(pageable));
    }

    //admin approve or reject for user summit topup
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

    @PutMapping("/admin/withdraw/{id}/review")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<WithdrawalResponse> reviewWithdrawal(
            @PathVariable Long id,
            @RequestParam boolean approve,
            @RequestParam(required = false) String adminRef,
            @RequestParam(required = false) String rejectionReason) {

        return ResponseEntity.ok(walletService.reviewWithdrawal(id, approve, adminRef, rejectionReason));
    }
}