package com.szn.escrow.module.negotiation.controller;

import com.szn.escrow.module.auth.security.CurrentUser;
import com.szn.escrow.module.auth.security.CustomUserDetails;
import com.szn.escrow.module.negotiation.dto.NegotiationDto;
import com.szn.escrow.module.negotiation.dto.SignalEventDto;
import com.szn.escrow.module.negotiation.service.HandoverService;
import com.szn.escrow.module.negotiation.service.NegotiationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1/negotiations")
@RequiredArgsConstructor
public class NegotiationController {

    private final NegotiationService negotiationService;
    private final SimpMessagingTemplate messagingTemplate;
    private final HandoverService handoverService;

    @PostMapping("/room")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<NegotiationDto.RoomResponse> createRoom(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody NegotiationDto.CreateRoomRequest request) {

        NegotiationDto.RoomResponse response = negotiationService.createRoom(currentUser.getId(), request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/room/{roomId}/offer")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<NegotiationDto.OfferResponse> makeOffer(
            @CurrentUser CustomUserDetails currentUser,
            @PathVariable Long roomId,
            @Valid @RequestBody NegotiationDto.MakeOfferRequest request) {

        request.setSenderId(currentUser.getId());
        NegotiationDto.OfferResponse response = negotiationService.makeOffer(
                roomId, currentUser.getId(), request);

        SignalEventDto event = SignalEventDto.builder()
                .type(SignalEventDto.EventType.OFFER_MADE)
                .roomId(roomId)
                .senderId(currentUser.getId())
                .payload(response)
                .timestamp(LocalDateTime.now())
                .build();

        messagingTemplate.convertAndSend("/topic/room/" + roomId, event);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/room/{roomId}/offer/{offerId}/accept")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<String> acceptOffer(
            @CurrentUser CustomUserDetails currentUser,
            @PathVariable Long roomId,
            @PathVariable Long offerId) {

        negotiationService.acceptOffer(roomId, offerId, currentUser.getId());

        SignalEventDto event = SignalEventDto.builder()
                .type(SignalEventDto.EventType.OFFER_ACCEPTED)
                .roomId(roomId)
                .senderId(currentUser.getId())
                .payload("Offer accepted! Funds locked in escrow. Entering Handover Lobby.")
                .timestamp(LocalDateTime.now())
                .build();

        messagingTemplate.convertAndSend("/topic/room/" + roomId, event);

        return ResponseEntity.ok("Offer accepted successfully. Funds frozen and price locked.");
    }

    @PostMapping("/room/{roomId}/ready")
    @PreAuthorize("hasAuthority('ROLE_ADMIN') or isAuthenticated()")
    public ResponseEntity<Void> markReady(
            @CurrentUser CustomUserDetails currentUser,
            @PathVariable Long roomId) {

        boolean isAdmin = currentUser.getAuthorities().stream()
                .anyMatch(a -> Objects.equals(a.getAuthority(), "ROLE_ADMIN"));

        handoverService.markParticipantReady(roomId, currentUser.getId(), isAdmin);

        SignalEventDto readyEvent = SignalEventDto.builder()
                .type(SignalEventDto.EventType.PARTICIPANT_READY)
                .roomId(roomId)
                .senderId(currentUser.getId())
                .payload(isAdmin ? "Admin connected as moderator." : "Participant is online and ready for handover.")
                .timestamp(LocalDateTime.now())
                .build();

        messagingTemplate.convertAndSend("/topic/room/" + roomId, readyEvent);

        if (handoverService.areBothParticipantsReady(roomId)) {
            SignalEventDto startEvent = SignalEventDto.builder()
                    .type(SignalEventDto.EventType.START_WEBRTC)
                    .roomId(roomId)
                    .payload("Both participants are ready. Launching camera feeds...")
                    .timestamp(LocalDateTime.now())
                    .build();

            messagingTemplate.convertAndSend("/topic/room/" + roomId, startEvent);
        }

        return ResponseEntity.ok().build();
    }
}