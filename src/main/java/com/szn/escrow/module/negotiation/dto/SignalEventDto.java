package com.szn.escrow.module.negotiation.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SignalEventDto {

    private EventType type;
    private Long roomId;
    private Long senderId;
    private Object payload;
    private LocalDateTime timestamp;

    public enum EventType {
        ROOM_CREATED,
        CHAT_MESSAGE,
        OFFER_MADE,
        OFFER_ACCEPTED,
        PARTICIPANT_READY,
        START_WEBRTC,
        WEBRTC_OFFER,
        WEBRTC_ANSWER,
        WEBRTC_ICE_CANDIDATE,
        HANDOVER_COMPLETED,
        HANDOVER_CANCELLED
    }
}