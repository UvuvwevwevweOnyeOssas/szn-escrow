package com.szn.escrow.module.listing.dto;

import com.szn.escrow.module.listing.entity.GameListing.ListingStatus;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GameListingResponse {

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
    private LocalDateTime createdAt;

    // Private — only for owner or admin
    private String gameAccountId;
    private String verificationCode;
}