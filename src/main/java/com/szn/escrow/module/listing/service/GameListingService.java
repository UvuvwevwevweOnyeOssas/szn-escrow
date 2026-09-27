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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class GameListingService {

    private final GameListingRepository listingRepository;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;
    private final TextEncryptor encryptor;

    public GameListingService(
            GameListingRepository listingRepository,
            UserRepository userRepository,
            FileStorageService fileStorageService,
            @Value("${app.security.encryptor.secret}") String secret,
            @Value("${app.security.encryptor.salt}") String salt) {
        this.listingRepository = listingRepository;
        this.userRepository = userRepository;
        this.fileStorageService = fileStorageService;
        this.encryptor = Encryptors.text(secret, salt);
    }

    @Transactional
    public GameListingResponse createListing(Long sellerId, CreateListingRequest request) {
        User seller = userRepository.findById(sellerId)
                .orElseThrow(() -> new IllegalArgumentException("User not found with ID: " + sellerId));

        if (seller.getRole() != Role.ROLE_SELLER && seller.getRole() != Role.ROLE_ADMIN) {
            throw new IllegalStateException("Only verified sellers can create listings.");
        }

        List<String> storedUrls = fileStorageService.storeListingImages(request.getImages());

        GameListing listing = GameListing.builder()
                .seller(seller)
                .title(request.getTitle())
                .gameName(request.getGameName())
                .platform(request.getPlatform())
                .description(request.getDescription())
                .price(request.getPrice())
                .accountEmail(encryptor.encrypt(request.getAccountEmail()))
                .accountPassword(encryptor.encrypt(request.getAccountPassword()))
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
        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public Page<GameListingResponse> getAllAvailableListings(Pageable pageable) {
        return listingRepository.findByStatus(ListingStatus.AVAILABLE, pageable)
                .map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public Page<GameListingResponse> searchAvailableListingsByGame(String gameName, Pageable pageable) {
        return listingRepository.findByStatusAndGameNameContainingIgnoreCase(ListingStatus.AVAILABLE, gameName, pageable)
                .map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public GameListingResponse getListingById(Long id, CustomUserDetails currentUser) {
        GameListing listing = listingRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Listing not found with ID: " + id));

        // If listing is not AVAILABLE, allow access ONLY to the owner seller or an Admin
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

        return mapToResponse(listing);
    }

    @Transactional(readOnly = true)
    public Page<GameListingResponse> getListingsBySeller(Long sellerId, Pageable pageable) {
        return listingRepository.findBySellerId(sellerId, pageable)
                .map(this::mapToResponse);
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
        return mapToResponse(listingRepository.save(listing));
    }

    @Transactional
    public GameListingResponse cancelListing(Long sellerId, Long listingId) {
        GameListing listing = listingRepository.findById(listingId)
                .orElseThrow(() -> new IllegalArgumentException("Listing not found with ID: " + listingId));

        if (!listing.getSeller().getId().equals(sellerId)) {
            throw new IllegalStateException("You are not authorized to cancel this listing.");
        }

        if (listing.getStatus() != ListingStatus.AVAILABLE && listing.getStatus() != ListingStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Only active or pending listings can be cancelled.");
        }

        listing.setStatus(ListingStatus.CANCELLED);
        return mapToResponse(listingRepository.save(listing));
    }

    private GameListingResponse mapToResponse(GameListing listing) {
        List<String> urls = listing.getImages().stream()
                .map(GameListingImage::getImageUrl)
                .toList();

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
                .accountEmail(encryptor.decrypt(listing.getAccountEmail()))
                .accountPassword(encryptor.decrypt(listing.getAccountPassword()))
                .createdAt(listing.getCreatedAt())
                .build();
    }
}