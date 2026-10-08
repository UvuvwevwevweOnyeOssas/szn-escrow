package com.szn.escrow.module.listing.controller;

import com.szn.escrow.module.auth.security.CurrentUser;
import com.szn.escrow.module.auth.security.CustomUserDetails;
import com.szn.escrow.module.listing.dto.AdminGameListingDetailResponse;
import com.szn.escrow.module.listing.dto.CreateListingRequest;
import com.szn.escrow.module.listing.dto.GameListingResponse;
import com.szn.escrow.module.listing.service.GameListingService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/listings")
public class GameListingController {

    private final GameListingService listingService;

    public GameListingController(GameListingService listingService) {
        this.listingService = listingService;
    }

    //create listing for seller
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('ROLE_SELLER', 'ROLE_ADMIN')")
    public ResponseEntity<GameListingResponse> createListing(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @ModelAttribute CreateListingRequest request) {

        GameListingResponse response = listingService.createListing(currentUser.getId(), request);
        return ResponseEntity.ok(response);
    }

    // for public listings after admin approve
    @GetMapping
    public ResponseEntity<Page<GameListingResponse>> getAllAvailableListings(
            @RequestParam(required = false) String gameName,
            @PageableDefault(size = 20) Pageable pageable) {

        if (gameName != null && !gameName.isBlank()) {
            return ResponseEntity.ok(listingService.searchAvailableListingsByGame(gameName, pageable));
        }
        return ResponseEntity.ok(listingService.getAllAvailableListings(pageable));
    }

    //get seller listing selected one by id
    @GetMapping("/{id}")
    public ResponseEntity<GameListingResponse> getListingById(
            @PathVariable Long id,
            @CurrentUser CustomUserDetails currentUser) {

        return ResponseEntity.ok(listingService.getListingById(id, currentUser));
    }

    @GetMapping("/verification-code")
    @PreAuthorize("hasAnyAuthority('ROLE_SELLER', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, String>> generateVerificationCode() {
        return ResponseEntity.ok(Map.of("code", listingService.generateVerificationCode()));
    }

    //get seller own listing he been listed
    @GetMapping("/my-listings")
    @PreAuthorize("hasAnyAuthority('ROLE_SELLER', 'ROLE_ADMIN')")
    public ResponseEntity<Page<GameListingResponse>> getMyListings(
            @CurrentUser CustomUserDetails currentUser,
            @PageableDefault(size = 20) Pageable pageable) {

        return ResponseEntity.ok(listingService.getListingsBySeller(currentUser.getId(), pageable));
    }

    //for admin got Pending listing from seller
    @GetMapping("/admin/pending")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<Page<AdminGameListingDetailResponse>> getPendingListings(
            @PageableDefault(size = 20) Pageable pageable) {

        return ResponseEntity.ok(listingService.getPendingListingsForAdmin(pageable));
    }

    //approve or reject by admin for listing
    @PutMapping("/admin/{id}/review")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<GameListingResponse> reviewListing(
            @PathVariable Long id,
            @RequestParam boolean approve) {

        return ResponseEntity.ok(listingService.reviewListing(id, approve));
    }

    //also cancel listing by admin or seller
    @PatchMapping("/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('ROLE_SELLER', 'ROLE_ADMIN')")
    public ResponseEntity<GameListingResponse> cancelListing(
            @CurrentUser CustomUserDetails currentUser,
            @PathVariable Long id) {

        return ResponseEntity.ok(listingService.cancelListing(currentUser.getId(), id));
    }

    @GetMapping("/games")
    public ResponseEntity<List<String>> getGameNames() {
        return ResponseEntity.ok(listingService.getAvailableGameNames());
    }

    @GetMapping("/platforms")
    public ResponseEntity<List<String>> getPlatforms() {
        return ResponseEntity.ok(listingService.getAvailablePlatforms());
    }
}