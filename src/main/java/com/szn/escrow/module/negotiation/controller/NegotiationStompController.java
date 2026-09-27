package com.szn.escrow.module.negotiation.controller;

import com.szn.escrow.module.negotiation.dto.NegotiationDto;
import com.szn.escrow.module.negotiation.dto.SignalEventDto;
import com.szn.escrow.module.negotiation.service.NegotiationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.security.Principal;
import java.time.LocalDateTime;

@Slf4j
@Controller
@RequiredArgsConstructor
public class NegotiationStompController {

    private final NegotiationService negotiationService;
    private final SimpMessagingTemplate messagingTemplate;

    /**
     * Handles real-time chat messages sent to /app/room/{roomId}/message
     */
    @MessageMapping("/room/{roomId}/message")
    public void handleChatMessage(
            @DestinationVariable Long roomId,
            @Payload NegotiationDto.SendMessageRequest request,
            Principal principal) {

        if (principal == null) {
            log.error("Unauthenticated attempt to send chat message in room {}", roomId);
            return;
        }

        Long senderId = Long.parseLong(principal.getName());

        // Process and save clean message via service
        NegotiationDto.MessageResponse response = negotiationService.sendMessage(
                roomId, senderId, request.getContent());

        // Broadcast saved message to room subscribers
        SignalEventDto event = SignalEventDto.builder()
                .type(SignalEventDto.EventType.CHAT_MESSAGE)
                .roomId(roomId)
                .senderId(senderId)
                .payload(response)
                .timestamp(LocalDateTime.now())
                .build();

        messagingTemplate.convertAndSend("/topic/room/" + roomId, event);
    }

    /**
     * Handles WebRTC signaling events (Offers, Answers, ICE Candidates) sent to /app/room/{roomId}/signal
     */
    @MessageMapping("/room/{roomId}/signal")
    public void handleWebRtcSignal(
            @DestinationVariable Long roomId,
            @Payload SignalEventDto signalRequest,
            Principal principal) {

        if (principal == null) {
            log.error("Unauthenticated attempt to send WebRTC signal in room {}", roomId);
            return;
        }

        Long senderId = Long.parseLong(principal.getName());

        // Attach sender context and room context safely from backend
        signalRequest.setRoomId(roomId);
        signalRequest.setSenderId(senderId);
        if (signalRequest.getTimestamp() == null) {
            signalRequest.setTimestamp(LocalDateTime.now());
        }

        // Relay WebRTC signal directly to all room participants
        messagingTemplate.convertAndSend("/topic/room/" + roomId, signalRequest);
    }
}