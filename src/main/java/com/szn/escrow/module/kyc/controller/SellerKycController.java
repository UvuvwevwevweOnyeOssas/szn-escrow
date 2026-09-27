package com.szn.escrow.module.kyc.controller;

import com.szn.escrow.module.auth.security.CurrentUser;
import com.szn.escrow.module.auth.security.CustomUserDetails;
import com.szn.escrow.module.kyc.dto.KycResponse;
import com.szn.escrow.module.kyc.dto.ReviewKycRequest;
import com.szn.escrow.module.kyc.dto.SubmitKycRequest;
import com.szn.escrow.module.kyc.service.SellerKycService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/kyc")
public class SellerKycController {

    private final SellerKycService kycService;

    public SellerKycController(SellerKycService kycService) {
        this.kycService = kycService;
    }


    // submit his cred to become seller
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

    //for admin to see pending sumitted userkyc
    @GetMapping("/admin/pending")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Page<KycResponse>> getPendingKycs(
            @PageableDefault(size = 20) Pageable pageable) {

        return ResponseEntity.ok(kycService.getPendingKycsForAdmin(pageable));
    }

    //for admin approw and reject userkyc
    @PutMapping("/admin/{id}/review")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<KycResponse> reviewKyc(
            @PathVariable Long id,
            @Valid @RequestBody ReviewKycRequest request) {

        return ResponseEntity.ok(kycService.reviewKyc(id, request));
    }
}