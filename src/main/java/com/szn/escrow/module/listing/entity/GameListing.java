package com.szn.escrow.module.listing.entity;

import com.szn.escrow.module.auth.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "game_listings")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GameListing {

    public enum ListingStatus {
        PENDING_APPROVAL,
        AVAILABLE,
        REJECTED,
        SOLD,
        CANCELLED,
        RESERVED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "seller_id", nullable = false)
    private User seller;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(name = "game_name", nullable = false)
    private String gameName;

    @Column(nullable = false)
    private String platform;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    /** Seller's in-game account ID. Private — visible only to seller and admin. */
    @Column(name = "game_account_id", nullable = false, length = 100)
    private String gameAccountId;

    /** Random code the seller must paste into their game bio for verification. */
    @Column(name = "verification_code", nullable = false, unique = true, length = 20)
    private String verificationCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ListingStatus status;

    @OneToMany(mappedBy = "listing", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<GameListingImage> images = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public void addImage(GameListingImage image) {
        images.add(image);
        image.setListing(this);
    }
}