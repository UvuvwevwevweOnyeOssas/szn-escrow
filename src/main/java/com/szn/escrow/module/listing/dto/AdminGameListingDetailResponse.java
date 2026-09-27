package com.szn.escrow.module.listing.dto;

import com.szn.escrow.module.listing.entity.GameListing.ListingStatus;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class AdminGameListingDetailResponse {
    private Long id;
    private Long sellerId;
    private String sellerUsername;
    private String title;
    private String gameName;
    private String platform;
    private String description;
    private BigDecimal price;
    private ListingStatus status;
    private List<String> imageUrls;

    // Decrypted sensitive credentials for Admin verification
    private String accountEmail;
    private String accountPassword;

    private LocalDateTime createdAt;
}