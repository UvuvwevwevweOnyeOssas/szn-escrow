package com.szn.escrow.module.negotiation.service;

import com.szn.escrow.module.listing.entity.GameListing;
import com.szn.escrow.module.listing.repository.GameListingRepository;
import com.szn.escrow.module.negotiation.dto.PlatformStatsResponse;
import com.szn.escrow.module.negotiation.entity.NegotiationRoom;
import com.szn.escrow.module.negotiation.entity.NegotiationStatus;
import com.szn.escrow.module.negotiation.repository.NegotiationRoomRepository;
import com.szn.escrow.module.notification.service.NotificationService;
import com.szn.escrow.module.wallet.service.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class HandoverService {

    private final NegotiationRoomRepository roomRepository;
    private final GameListingRepository listingRepository;
    private final WalletService walletService;
    private final NotificationService notificationService;

    private static final BigDecimal COMMISSION_RATE = new BigDecimal("0.08"); // 8% Platform Fee

    private final Map<Long, Map<Long, Boolean>> roomReadinessMap = new ConcurrentHashMap<>();

    @Transactional
    public void completeHandoverAndSettle(Long roomId) {
        NegotiationRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Room not found with ID: " + roomId));

        if (room.getStatus() != NegotiationStatus.AGREED) {
            throw new IllegalStateException("Room must be in AGREED status to settle.");
        }

        GameListing listing = listingRepository.findById(room.getListingId())
                .orElseThrow(() -> new IllegalArgumentException("Listing not found with ID: " + room.getListingId()));

        BigDecimal agreedPrice = room.getAgreedPrice();
        BigDecimal platformFee = agreedPrice.multiply(COMMISSION_RATE);
        BigDecimal sellerPayout = agreedPrice.subtract(platformFee);

        // 1. Deduct frozen funds from buyer
        walletService.deductFrozenFunds(room.getBuyerId(), agreedPrice);

        // 2. Disburse net funds to seller
        walletService.addAvailableBalance(room.getSellerId(), sellerPayout);

        // 3. Mark room completed and listing sold
        room.setStatus(NegotiationStatus.COMPLETED);
        roomRepository.save(room);

        listing.setStatus(GameListing.ListingStatus.SOLD);
        listingRepository.save(listing);

        // 4. Clean up in-memory state
        clearReadiness(roomId);

        // 5. Notify both sides
        try {
            notificationService.create(
                    room.getBuyerId(),
                    "HANDOVER_COMPLETED",
                    "Trade completed",
                    "The account has been transferred. Thanks for trading safely.",
                    "/negotiations/room/" + roomId
            );
        } catch (Exception e) {
            log.warn("Failed to notify buyer about completed handover: {}", e.getMessage());
        }

        try {
            notificationService.create(
                    room.getSellerId(),
                    "HANDOVER_COMPLETED",
                    "Trade completed",
                    "Funds have been released to your wallet.",
                    "/negotiations/room/" + roomId
            );
        } catch (Exception e) {
            log.warn("Failed to notify seller about completed handover: {}", e.getMessage());
        }
    }

    @Transactional
    public void markParticipantReady(Long roomId, Long userId, boolean isAdmin) {
        NegotiationRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Room not found"));

        if (room.getStatus() != NegotiationStatus.AGREED) {
            throw new IllegalStateException("Room is not in AGREED status for handover.");
        }

        if (!isAdmin) {
            roomReadinessMap.computeIfAbsent(roomId, k -> new ConcurrentHashMap<>()).put(userId, true);
        }
    }

    @Transactional
    public void cancelHandover(Long roomId, String reason) {
        NegotiationRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Room not found"));

        if (room.getStatus() != NegotiationStatus.AGREED) {
            throw new IllegalStateException(
                    "Only AGREED deals can be cancelled. Current status: " + room.getStatus()
            );
        }

        // 1. Unfreeze buyer's funds
        if (room.getAgreedPrice() != null) {
            walletService.unfreezeFunds(room.getBuyerId(), room.getAgreedPrice());
        }

        // 2. Mark room cancelled
        room.setStatus(NegotiationStatus.CANCELLED);
        roomRepository.save(room);

        // 3. Reset the listing back to AVAILABLE
        GameListing listing = listingRepository.findById(room.getListingId())
                .orElseThrow(() -> new IllegalArgumentException("Listing not found"));
        listing.setStatus(GameListing.ListingStatus.AVAILABLE);
        listingRepository.save(listing);

        // 4. Clear any readiness state
        clearReadiness(roomId);

        // 5. Notify buyer + seller
        String reasonText = (reason == null || reason.isBlank())
                ? "The deal was cancelled by an admin."
                : "Reason: " + reason;

        try {
            notificationService.create(
                    room.getBuyerId(),
                    "DEAL_CANCELLED",
                    "Deal cancelled",
                    reasonText + " Your frozen funds have been released back to your wallet.",
                    "/negotiations/room/" + roomId
            );
        } catch (Exception e) {
            log.warn("Failed to notify buyer about cancellation: {}", e.getMessage());
        }

        try {
            notificationService.create(
                    room.getSellerId(),
                    "DEAL_CANCELLED",
                    "Deal cancelled",
                    reasonText,
                    "/negotiations/room/" + roomId
            );
        } catch (Exception e) {
            log.warn("Failed to notify seller about cancellation: {}", e.getMessage());
        }
    }
    public boolean areBothParticipantsReady(Long roomId) {
        NegotiationRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Room not found"));

        Map<Long, Boolean> readiness = roomReadinessMap.get(roomId);
        if (readiness == null) return false;

        boolean buyerReady = readiness.getOrDefault(room.getBuyerId(), false);
        boolean sellerReady = readiness.getOrDefault(room.getSellerId(), false);

        return buyerReady && sellerReady;
    }

    public void clearReadiness(Long roomId) {
        roomReadinessMap.remove(roomId);
    }

    @Transactional(readOnly = true)
    public PlatformStatsResponse getPlatformStats() {
        long completedCount = roomRepository.countByStatus(NegotiationStatus.COMPLETED);
        BigDecimal totalVolume = roomRepository.sumTotalCompletedVolume().orElse(BigDecimal.ZERO);
        BigDecimal totalRevenue = totalVolume.multiply(COMMISSION_RATE);

        return PlatformStatsResponse.builder()
                .totalCompletedDeals(completedCount)
                .totalTradedVolume(totalVolume)
                .platformCommissionRate(COMMISSION_RATE)
                .totalPlatformRevenue(totalRevenue)
                .build();
    }
}