package com.szn.escrow.module.negotiation.service;

import com.szn.escrow.module.auth.repository.UserRepository;
import com.szn.escrow.module.listing.entity.GameListing;
import com.szn.escrow.module.listing.repository.GameListingRepository;
import com.szn.escrow.module.negotiation.dto.NegotiationDto;
import com.szn.escrow.module.negotiation.dto.SignalEventDto;
import com.szn.escrow.module.negotiation.entity.*;
import com.szn.escrow.module.negotiation.repository.*;
import com.szn.escrow.module.wallet.service.WalletService;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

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
    private final SimpMessagingTemplate messagingTemplate;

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

        // Notify seller live over their private notification channel
        SignalEventDto notification = SignalEventDto.builder()
                .type(SignalEventDto.EventType.ROOM_CREATED)
                .roomId(savedRoom.getId())
                .senderId(buyerId)
                .payload(response)
                .timestamp(LocalDateTime.now())
                .build();

        messagingTemplate.convertAndSend("/topic/user/" + actualSellerId + "/notifications", notification);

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

        return mapToOfferResponse(offerRepository.save(offer));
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