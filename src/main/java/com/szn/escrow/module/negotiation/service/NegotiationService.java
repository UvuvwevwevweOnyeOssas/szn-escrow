package com.szn.escrow.module.negotiation.service;

import com.szn.escrow.module.auth.repository.UserRepository;
import com.szn.escrow.module.listing.entity.GameListing;
import com.szn.escrow.module.listing.repository.GameListingRepository;
import com.szn.escrow.module.negotiation.dto.NegotiationDto;
import com.szn.escrow.module.negotiation.entity.*;
import com.szn.escrow.module.negotiation.repository.*;
import com.szn.escrow.module.notification.service.NotificationService;
import com.szn.escrow.module.wallet.service.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NegotiationService {

    private final NegotiationRoomRepository roomRepository;
    private final NegotiationMessageRepository messageRepository;
    private final NegotiationOfferRepository offerRepository;
    private final ChatFilterService chatFilterService;
    private final UserRepository userRepository;
    private final GameListingRepository listingRepository;
    private final WalletService walletService;
    private final NotificationService notificationService;

    @Transactional
    public NegotiationDto.RoomResponse createRoom(Long buyerId, NegotiationDto.CreateRoomRequest request) {
        validateBuyerBalance(buyerId, request.getInitialPrice());

        GameListing listing = listingRepository.findById(request.getListingId())
                .orElseThrow(() -> new IllegalArgumentException("Listing with ID " + request.getListingId() + " does not exist."));

        Long actualSellerId = listing.getSeller().getId();

        if (!actualSellerId.equals(request.getSellerId())) {
            throw new IllegalArgumentException("Provided seller ID does not match the actual owner of this listing.");
        }

        if (actualSellerId.equals(buyerId)) {
            throw new IllegalArgumentException("Sellers cannot initiate a negotiation room on their own listing.");
        }

        if (listing.getStatus() == GameListing.ListingStatus.RESERVED) {
            throw new IllegalStateException(
                    "This listing is currently reserved by another buyer."
            );
        }
        if (listing.getStatus() == GameListing.ListingStatus.SOLD) {
            throw new IllegalStateException(
                    "This listing has already been sold."
            );
        }

        userRepository.findById(request.getSellerId())
                .orElseThrow(() -> new IllegalArgumentException("Seller with ID " + request.getSellerId() + " does not exist."));

        roomRepository.findByListingIdAndBuyerIdAndStatus(request.getListingId(), buyerId, NegotiationStatus.OPEN)
                .ifPresent(existingRoom -> {
                    throw new IllegalStateException("An open negotiation room already exists for this listing.");
                });

        NegotiationRoom room = NegotiationRoom.builder()
                .listingId(request.getListingId())
                .buyerId(buyerId)
                .sellerId(actualSellerId)
                .initialPrice(request.getInitialPrice())
                .status(NegotiationStatus.OPEN)
                .build();
        NegotiationRoom savedRoom = roomRepository.save(room);

        NegotiationOffer initialOffer = NegotiationOffer.builder()
                .roomId(savedRoom.getId())
                .senderId(buyerId)
                .offeredPrice(request.getInitialPrice())
                .note("Initial opening offer")
                .status(OfferStatus.PENDING)
                .build();
        offerRepository.save(initialOffer);

        NegotiationDto.RoomResponse response = mapToRoomResponse(savedRoom);

        try {
            notificationService.create(
                    actualSellerId,
                    "ROOM_CREATED",
                    "New negotiation started",
                    "A buyer opened a negotiation on your listing.",
                    "/negotiations/room/" + savedRoom.getId()
            );
        } catch (Exception e) {
            log.warn("Failed to notify seller about new room: {}", e.getMessage());
        }

        try {
            notificationService.notifyAdmins(
                    "ROOM_CREATED",
                    "New negotiation room",
                    "Buyer #" + buyerId + " opened a room on listing #" + request.getListingId()
                            + " (Room #" + savedRoom.getId() + ").",
                    "/negotiations/room/" + savedRoom.getId()
            );
        } catch (Exception e) {
            log.warn("Failed to notify admins about new room: {}", e.getMessage());
        }

        return response;
    }

    @Transactional
    public NegotiationDto.MessageResponse sendMessage(Long roomId, Long senderId, String rawContent) {
        NegotiationRoom room = getValidRoom(roomId, senderId);

        if (room.getStatus() != NegotiationStatus.OPEN) {
            throw new IllegalStateException("Cannot send messages in a closed or agreed negotiation.");
        }

        String cleanContent = chatFilterService.filterMessage(rawContent);

        NegotiationMessage message = NegotiationMessage.builder()
                .roomId(roomId)
                .senderId(senderId)
                .content(cleanContent)
                .build();

        return mapToMessageResponse(messageRepository.save(message));
    }

    @Transactional
    public NegotiationDto.OfferResponse makeOffer(Long roomId, Long senderId, NegotiationDto.MakeOfferRequest request) {
        NegotiationRoom room = getValidRoom(roomId, senderId);

        if (room.getStatus() != NegotiationStatus.OPEN) {
            throw new IllegalStateException("Cannot make offers in a closed room.");
        }

        if (senderId.equals(room.getBuyerId())) {
            validateBuyerBalance(senderId, request.getOfferedPrice());
        }

        List<NegotiationOffer> activeOffers = offerRepository.findByRoomIdAndStatus(roomId, OfferStatus.PENDING);
        for (NegotiationOffer oldOffer : activeOffers) {
            oldOffer.setStatus(OfferStatus.SUPERSEDED);
        }
        offerRepository.saveAll(activeOffers);

        String cleanNote = request.getNote() != null ? chatFilterService.filterMessage(request.getNote()) : null;

        NegotiationOffer offer = NegotiationOffer.builder()
                .roomId(roomId)
                .senderId(senderId)
                .offeredPrice(request.getOfferedPrice())
                .note(cleanNote)
                .status(OfferStatus.PENDING)
                .build();

        NegotiationDto.OfferResponse response = mapToOfferResponse(offerRepository.save(offer));

        Long recipient = senderId.equals(room.getBuyerId())
                ? room.getSellerId()
                : room.getBuyerId();

        try {
            notificationService.create(
                    recipient,
                    "OFFER_MADE",
                    "New offer received",
                    "An offer of " + request.getOfferedPrice() + " MMK was made.",
                    "/negotiations/room/" + roomId
            );
        } catch (Exception e) {
            log.warn("Failed to notify about offer: {}", e.getMessage());
        }

        return response;
    }

    @Transactional
    public void acceptOffer(Long roomId, Long offerId, Long acceptingUserId) {
        NegotiationRoom room = getValidRoom(roomId, acceptingUserId);

        NegotiationOffer offer = offerRepository.findById(offerId)
                .orElseThrow(() -> new IllegalArgumentException("Offer not found"));

        if (!offer.getRoomId().equals(roomId)) {
            throw new IllegalArgumentException("Offer does not belong to this negotiation room.");
        }

        if (offer.getSenderId().equals(acceptingUserId)) {
            throw new IllegalArgumentException("You cannot accept your own offer.");
        }

        if (offer.getStatus() != OfferStatus.PENDING) {
            throw new IllegalStateException("This offer is no longer valid.");
        }

        validateBuyerBalance(room.getBuyerId(), offer.getOfferedPrice());

        walletService.freezeFunds(room.getBuyerId(), offer.getOfferedPrice());

        offer.setStatus(OfferStatus.ACCEPTED);
        room.setAgreedPrice(offer.getOfferedPrice());
        room.setStatus(NegotiationStatus.AGREED);

        offerRepository.save(offer);
        roomRepository.save(room);

        // ================== NEW: reserve listing + cancel other rooms ==================

        // 1. Reserve the listing (only if it's still AVAILABLE)
        GameListing listing = listingRepository.findById(room.getListingId())
                .orElseThrow(() -> new IllegalArgumentException("Listing not found"));

        if (listing.getStatus() != GameListing.ListingStatus.AVAILABLE) {
            throw new IllegalStateException(
                    "This listing is no longer available. Current status: " + listing.getStatus()
            );
        }
        listing.setStatus(GameListing.ListingStatus.RESERVED);
        listingRepository.save(listing);

        // 2. Cancel every other OPEN room for this listing
        List<NegotiationRoom> otherRooms = roomRepository.findByListingIdAndStatusAndIdNot(
                room.getListingId(),
                NegotiationStatus.OPEN,
                roomId
        );

        for (NegotiationRoom other : otherRooms) {
            other.setStatus(NegotiationStatus.CANCELLED);
            roomRepository.save(other);

            try {
                notificationService.create(
                        other.getBuyerId(),
                        "ROOM_CANCELLED",
                        "Negotiation closed",
                        "The listing was reserved by another buyer. Your room has been closed.",
                        "/negotiations/room/" + other.getId()
                );
            } catch (Exception e) {
                log.warn("Failed to notify buyer {} about room cancellation: {}",
                        other.getBuyerId(), e.getMessage());
            }
        }

        // ================ END NEW ================

        try {
            notificationService.create(
                    room.getBuyerId(),
                    "OFFER_ACCEPTED",
                    "Offer accepted",
                    "Funds are frozen in escrow. Proceed to the video handover.",
                    "/negotiations/room/" + roomId
            );
        } catch (Exception e) {
            log.warn("Failed to notify buyer about accepted offer: {}", e.getMessage());
        }

        try {
            notificationService.create(
                    room.getSellerId(),
                    "OFFER_ACCEPTED",
                    "Your offer was accepted",
                    "Funds are frozen in escrow. Proceed to the video handover.",
                    "/negotiations/room/" + roomId
            );
        } catch (Exception e) {
            log.warn("Failed to notify seller about accepted offer: {}", e.getMessage());
        }
    }

    private void validateBuyerBalance(Long buyerId, BigDecimal requiredAmount) {
        BigDecimal availableBalance = walletService.getAvailableBalance(buyerId);
        if (availableBalance.compareTo(requiredAmount) < 0) {
            throw new IllegalArgumentException("Insufficient wallet balance to place/accept this offer.");
        }
    }

    private NegotiationRoom getValidRoom(Long roomId, Long userId) {
        NegotiationRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Negotiation room not found"));

        if (!room.getBuyerId().equals(userId) && !room.getSellerId().equals(userId)) {
            throw new IllegalArgumentException("User is not a participant in this room.");
        }
        return room;
    }

    @Transactional(readOnly = true)
    public NegotiationDto.RoomResponse getRoom(Long roomId, Long userId, boolean isAdmin) {
        NegotiationRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Negotiation room not found"));

        if (!isAdmin
                && !room.getBuyerId().equals(userId)
                && !room.getSellerId().equals(userId)) {
            throw new IllegalArgumentException("User is not a participant in this room.");
        }

        return mapToRoomResponse(room);
    }

    @Transactional(readOnly = true)
    public List<NegotiationDto.MessageResponse> getMessages(Long roomId, Long userId, boolean isAdmin) {
        if (!isAdmin) {
            getValidRoom(roomId, userId);
        }
        return messageRepository.findByRoomIdOrderBySentAtAsc(roomId)
                .stream()
                .map(this::mapToMessageResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<NegotiationDto.OfferResponse> getOffers(Long roomId, Long userId, boolean isAdmin) {
        if (!isAdmin) {
            getValidRoom(roomId, userId);
        }
        return offerRepository.findByRoomIdOrderByCreatedAtDesc(roomId)
                .stream()
                .map(this::mapToOfferResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<NegotiationDto.RoomResponse> getMyRooms(Long userId, Pageable pageable) {
        return roomRepository.findByBuyerIdOrSellerId(userId, userId, pageable)
                .map(this::mapToRoomResponse);
    }

    private NegotiationDto.RoomResponse mapToRoomResponse(NegotiationRoom room) {
        return NegotiationDto.RoomResponse.builder()
                .id(room.getId())
                .listingId(room.getListingId())
                .buyerId(room.getBuyerId())
                .sellerId(room.getSellerId())
                .initialPrice(room.getInitialPrice())
                .agreedPrice(room.getAgreedPrice())
                .status(room.getStatus())
                .createdAt(room.getCreatedAt())
                .updatedAt(room.getUpdatedAt())
                .build();
    }

    private NegotiationDto.MessageResponse mapToMessageResponse(NegotiationMessage message) {
        return NegotiationDto.MessageResponse.builder()
                .id(message.getId())
                .roomId(message.getRoomId())
                .senderId(message.getSenderId())
                .content(message.getContent())
                .sentAt(message.getSentAt())
                .build();
    }

    private NegotiationDto.OfferResponse mapToOfferResponse(NegotiationOffer offer) {
        return NegotiationDto.OfferResponse.builder()
                .id(offer.getId())
                .roomId(offer.getRoomId())
                .senderId(offer.getSenderId())
                .offeredPrice(offer.getOfferedPrice())
                .note(offer.getNote())
                .status(offer.getStatus())
                .createdAt(offer.getCreatedAt())
                .build();
    }
}