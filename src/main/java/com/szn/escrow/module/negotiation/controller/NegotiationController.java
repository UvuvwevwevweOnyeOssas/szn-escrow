package com.szn.escrow.module.negotiation.controller;

import com.szn.escrow.module.auth.security.CurrentUser;
import com.szn.escrow.module.auth.security.CustomUserDetails;
import com.szn.escrow.module.negotiation.dto.NegotiationDto;
import com.szn.escrow.module.negotiation.dto.SignalEventDto;
import com.szn.escrow.module.negotiation.service.HandoverService;
import com.szn.escrow.module.negotiation.service.NegotiationService;
import com.szn.escrow.module.notification.service.NotificationService;   // 👈 add
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;                                        // 👈 add
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Slf4j
@RestController
@RequestMapping("/api/v1/negotiations")
@RequiredArgsConstructor
public class NegotiationController {

    private final NegotiationService negotiationService;
    private final SimpMessagingTemplate messagingTemplate;
    private final HandoverService handoverService;
    private final NotificationService notificationService;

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

            // 👇 notify admins that the video call has started
            try {
                notificationService.notifyAdmins(
                        "VIDEO_CALL_STARTED",
                        "Video handover started",
                        "Both participants joined Room #" + roomId
                                + ". Join now as moderator.",
                        "/negotiations/room/" + roomId
                );
            } catch (Exception e) {
                log.warn("Failed to notify admins about video call: {}", e.getMessage());
            }
        }

        return ResponseEntity.ok().build();
    }

    @GetMapping("/room/{roomId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<NegotiationDto.RoomResponse> getRoom(
            @CurrentUser CustomUserDetails currentUser,
            @PathVariable Long roomId) {

        boolean isAdmin = currentUser.getAuthorities().stream()
                .anyMatch(a -> Objects.equals(a.getAuthority(), "ROLE_ADMIN"));

        return ResponseEntity.ok(
                negotiationService.getRoom(roomId, currentUser.getId(), isAdmin)
        );
    }

    @GetMapping("/room/{roomId}/messages")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<NegotiationDto.MessageResponse>> getMessages(
            @CurrentUser CustomUserDetails currentUser,
            @PathVariable Long roomId) {

        boolean isAdmin = currentUser.getAuthorities().stream()
                .anyMatch(a -> Objects.equals(a.getAuthority(), "ROLE_ADMIN"));

        return ResponseEntity.ok(
                negotiationService.getMessages(roomId, currentUser.getId(), isAdmin)
        );
    }

    @GetMapping("/room/{roomId}/offers")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<NegotiationDto.OfferResponse>> getOffers(
            @CurrentUser CustomUserDetails currentUser,
            @PathVariable Long roomId) {

        boolean isAdmin = currentUser.getAuthorities().stream()
                .anyMatch(a -> Objects.equals(a.getAuthority(), "ROLE_ADMIN"));

        return ResponseEntity.ok(
                negotiationService.getOffers(roomId, currentUser.getId(), isAdmin)
        );
    }

    @GetMapping("/room/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Page<NegotiationDto.RoomResponse>> getMyRooms(
            @CurrentUser CustomUserDetails currentUser,
            @PageableDefault(size = 20) Pageable pageable) {

        return ResponseEntity.ok(negotiationService.getMyRooms(currentUser.getId(), pageable));
    }
}