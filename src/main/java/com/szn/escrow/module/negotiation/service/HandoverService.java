package com.szn.escrow.module.negotiation.service;

import com.szn.escrow.module.listing.entity.GameListing;
import com.szn.escrow.module.listing.repository.GameListingRepository;
import com.szn.escrow.module.negotiation.dto.PlatformStatsResponse;
import com.szn.escrow.module.negotiation.entity.NegotiationRoom;
import com.szn.escrow.module.negotiation.entity.NegotiationStatus;
import com.szn.escrow.module.negotiation.repository.NegotiationRoomRepository;
import com.szn.escrow.module.wallet.service.WalletService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class HandoverService {

    private final NegotiationRoomRepository roomRepository;
    private final GameListingRepository listingRepository;
    private final WalletService walletService;
    private final TextEncryptor textEncryptor;

    private static final BigDecimal COMMISSION_RATE = new BigDecimal("0.08"); // 8% Platform Fee

    private final Map<Long, Map<Long, Boolean>> roomReadinessMap = new ConcurrentHashMap<>();

    @Transactional(readOnly = true)
    public String getDecryptedCredentialsForAdmin(Long roomId) {
        NegotiationRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Negotiation room not found"));

        GameListing listing = listingRepository.findById(room.getListingId())
                .orElseThrow(() -> new IllegalArgumentException("Listing not found"));

        String decryptedEmail = textEncryptor.decrypt(listing.getAccountEmail());
        String decryptedPassword = textEncryptor.decrypt(listing.getAccountPassword());

        return String.format("Account Email/User: %s | Account Password: %s", decryptedEmail, decryptedPassword);
    }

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