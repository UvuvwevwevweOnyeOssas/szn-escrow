package com.szn.escrow.module.listing.service;

import com.szn.escrow.common.service.FileStorageService;
import com.szn.escrow.module.auth.entity.Role;
import com.szn.escrow.module.auth.entity.User;
import com.szn.escrow.module.auth.repository.UserRepository;
import com.szn.escrow.module.auth.security.CustomUserDetails;
import com.szn.escrow.module.listing.dto.AdminGameListingDetailResponse;
import com.szn.escrow.module.listing.dto.CreateListingRequest;
import com.szn.escrow.module.listing.dto.GameListingResponse;
import com.szn.escrow.module.listing.entity.GameListing;
import com.szn.escrow.module.listing.entity.GameListing.ListingStatus;
import com.szn.escrow.module.listing.entity.GameListingImage;
import com.szn.escrow.module.listing.repository.GameListingRepository;
import com.szn.escrow.module.notification.service.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.List;

@Slf4j
@Service
public class GameListingService {

    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 6;

    private final GameListingRepository listingRepository;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;
    private final NotificationService notificationService;

    public GameListingService(
            GameListingRepository listingRepository,
            UserRepository userRepository,
            FileStorageService fileStorageService,
            NotificationService notificationService) {
        this.listingRepository = listingRepository;
        this.userRepository = userRepository;
        this.fileStorageService = fileStorageService;
        this.notificationService = notificationService;
    }

    public String generateVerificationCode() {
        SecureRandom rng = new SecureRandom();
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder("SZN-");
            for (int i = 0; i < CODE_LENGTH; i++) {
                sb.append(CODE_ALPHABET.charAt(rng.nextInt(CODE_ALPHABET.length())));
            }
            String code = sb.toString();
            if (!listingRepository.existsByVerificationCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Could not generate a unique code, try again.");
    }

    @Transactional
    public GameListingResponse createListing(Long sellerId, CreateListingRequest request) {
        User seller = userRepository.findById(sellerId)
                .orElseThrow(() -> new IllegalArgumentException("User not found with ID: " + sellerId));

        if (seller.getRole() != Role.ROLE_SELLER && seller.getRole() != Role.ROLE_ADMIN) {
            throw new IllegalStateException("Only verified sellers can create listings.");
        }

        if (listingRepository.existsByVerificationCode(request.getVerificationCode())) {
            throw new IllegalArgumentException(
                    "This verification code was already used. Please generate a new one.");
        }

        List<String> storedUrls = fileStorageService.storeListingImages(request.getImages());

        GameListing listing = GameListing.builder()
                .seller(seller)
                .title(request.getTitle())
                .gameName(request.getGameName())
                .platform(request.getPlatform())
                .description(request.getDescription())
                .price(request.getPrice())
                .gameAccountId(request.getGameAccountId())
                .verificationCode(request.getVerificationCode())
                .status(ListingStatus.PENDING_APPROVAL)
                .build();

        boolean isFirst = true;
        for (String url : storedUrls) {
            GameListingImage img = GameListingImage.builder()
                    .imageUrl(url)
                    .isPrimary(isFirst)
                    .build();
            listing.addImage(img);
            isFirst = false;
        }

        GameListing saved = listingRepository.save(listing);

        // Notify admins about the new listing awaiting approval
        try {
            notificationService.notifyAdmins(
                    "LISTING_SUBMITTED",
                    "New listing pending approval",
                    seller.getUsername() + " submitted '" + saved.getTitle() + "' for review.",
                    "/admin/listings"
            );
        } catch (Exception e) {
            log.warn("Failed to notify admins about listing: {}", e.getMessage());
        }

        return mapToResponse(saved, sellerId);
    }

    @Transactional(readOnly = true)
    public Page<GameListingResponse> getAllAvailableListings(Pageable pageable) {
        return listingRepository
                .findByStatusIn(
                        List.of(ListingStatus.AVAILABLE, ListingStatus.RESERVED),
                        pageable
                )
                .map(l -> mapToResponse(l, null));
    }

    @Transactional(readOnly = true)
    public Page<GameListingResponse> searchAvailableListingsByGame(String gameName, Pageable pageable) {
        return listingRepository
                .findByStatusInAndGameNameContainingIgnoreCase(
                        List.of(ListingStatus.AVAILABLE, ListingStatus.RESERVED),
                        gameName,
                        pageable
                )
                .map(l -> mapToResponse(l, null));
    }

    @Transactional(readOnly = true)
    public GameListingResponse getListingById(Long id, CustomUserDetails currentUser) {
        GameListing listing = listingRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Listing not found with ID: " + id));

        if (listing.getStatus() != ListingStatus.AVAILABLE) {
            if (currentUser == null) {
                throw new AccessDeniedException("You are not authorized to view this pending or unlisted item.");
            }
            boolean isOwner = listing.getSeller().getId().equals(currentUser.getId());
            boolean isAdmin = currentUser.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            if (!isOwner && !isAdmin) {
                throw new AccessDeniedException("You are not authorized to view this listing.");
            }
        }

        Long viewerId = currentUser != null ? currentUser.getId() : null;
        boolean viewerIsAdmin = currentUser != null && currentUser.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        return mapToResponse(listing, viewerId, viewerIsAdmin);
    }

    @Transactional(readOnly = true)
    public Page<GameListingResponse> getListingsBySeller(Long sellerId, Pageable pageable) {
        return listingRepository.findBySellerId(sellerId, pageable)
                .map(l -> mapToResponse(l, sellerId));
    }

    @Transactional(readOnly = true)
    public Page<AdminGameListingDetailResponse> getPendingListingsForAdmin(Pageable pageable) {
        return listingRepository.findByStatus(ListingStatus.PENDING_APPROVAL, pageable)
                .map(this::mapToAdminDetailResponse);
    }

    @Transactional
    public GameListingResponse reviewListing(Long listingId, boolean approve) {
        GameListing listing = listingRepository.findById(listingId)
                .orElseThrow(() -> new IllegalArgumentException("Listing not found with ID: " + listingId));

        if (listing.getStatus() != ListingStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Only pending listings can be reviewed.");
        }

        listing.setStatus(approve ? ListingStatus.AVAILABLE : ListingStatus.REJECTED);
        GameListing saved = listingRepository.save(listing);

        try {
            if (approve) {
                notificationService.create(saved.getSeller().getId(),
                        "LISTING_APPROVED", "Listing approved",
                        "'" + saved.getTitle() + "' is now live on the marketplace.",
                        "/listings/" + saved.getId());
            } else {
                notificationService.create(saved.getSeller().getId(),
                        "LISTING_REJECTED", "Listing rejected",
                        "Your listing was not approved. You can edit it from your listings page.",
                        "/listings/mine");
            }
        } catch (Exception e) {
            log.warn("Failed to notify seller about listing review: {}", e.getMessage());
        }

        return mapToResponse(saved, null);
    }

    @Transactional
    public GameListingResponse cancelListing(Long sellerId, Long listingId) {
        GameListing listing = listingRepository.findById(listingId)
                .orElseThrow(() -> new IllegalArgumentException("Listing not found with ID: " + listingId));

        if (!listing.getSeller().getId().equals(sellerId)) {
            throw new IllegalStateException("You are not authorized to cancel this listing.");
        }
        if (listing.getStatus() != ListingStatus.AVAILABLE
                && listing.getStatus() != ListingStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Only active or pending listings can be cancelled.");
        }

        listing.setStatus(ListingStatus.CANCELLED);
        return mapToResponse(listingRepository.save(listing), sellerId);
    }

    @Transactional(readOnly = true)
    public List<String> getAvailableGameNames() {
        return listingRepository.findDistinctGameNamesByStatus(ListingStatus.AVAILABLE);
    }

    @Transactional(readOnly = true)
    public List<String> getAvailablePlatforms() {
        return listingRepository.findDistinctPlatformsByStatus(ListingStatus.AVAILABLE);
    }

    // --- mappers ---

    private GameListingResponse mapToResponse(GameListing listing, Long viewerId) {
        return mapToResponse(listing, viewerId, false);
    }

    private GameListingResponse mapToResponse(GameListing listing, Long viewerId, boolean isAdmin) {
        List<String> urls = listing.getImages().stream()
                .map(GameListingImage::getImageUrl)
                .toList();

        boolean canSeePrivate =
                isAdmin ||
                        (viewerId != null && listing.getSeller().getId().equals(viewerId));

        return GameListingResponse.builder()
                .id(listing.getId())
                .sellerId(listing.getSeller().getId())
                .sellerUsername(listing.getSeller().getUsername())
                .title(listing.getTitle())
                .gameName(listing.getGameName())
                .platform(listing.getPlatform())
                .description(listing.getDescription())
                .price(listing.getPrice())
                .status(listing.getStatus())
                .imageUrls(urls)
                .createdAt(listing.getCreatedAt())
                .gameAccountId(canSeePrivate ? listing.getGameAccountId() : null)
                .verificationCode(canSeePrivate ? listing.getVerificationCode() : null)
                .build();
    }

    private AdminGameListingDetailResponse mapToAdminDetailResponse(GameListing listing) {
        List<String> urls = listing.getImages().stream()
                .map(GameListingImage::getImageUrl)
                .toList();

        return AdminGameListingDetailResponse.builder()
                .id(listing.getId())
                .sellerId(listing.getSeller().getId())
                .sellerUsername(listing.getSeller().getUsername())
                .title(listing.getTitle())
                .gameName(listing.getGameName())
                .platform(listing.getPlatform())
                .description(listing.getDescription())
                .price(listing.getPrice())
                .status(listing.getStatus())
                .imageUrls(urls)
                .createdAt(listing.getCreatedAt())
                .gameAccountId(listing.getGameAccountId())
                .verificationCode(listing.getVerificationCode())
                .build();
    }
}