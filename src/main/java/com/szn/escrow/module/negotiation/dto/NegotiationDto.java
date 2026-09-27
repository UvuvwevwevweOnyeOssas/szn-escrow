package com.szn.escrow.module.negotiation.dto;

import com.szn.escrow.module.negotiation.entity.NegotiationStatus;
import com.szn.escrow.module.negotiation.entity.OfferStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class NegotiationDto {

    // --- REQUEST DTOs ---

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateRoomRequest {
        @NotNull(message = "Listing ID is required")
        private Long listingId;

        @NotNull(message = "Seller ID is required")
        private Long sellerId;

        @NotNull(message = "Initial price is required")
        @DecimalMin(value = "0.01", message = "Initial price must be greater than zero")
        private BigDecimal initialPrice;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SendMessageRequest {
        @NotBlank(message = "Message content cannot be empty")
        private String content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MakeOfferRequest {
        private Long senderId;

        @NotNull(message = "Offered price is required")
        @DecimalMin(value = "0.01", message = "Offered price must be greater than zero")
        private BigDecimal offeredPrice;

        private String note;
    }

    // --- RESPONSE DTOs ---

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RoomResponse {
        private Long id;
        private Long listingId;
        private Long buyerId;
        private Long sellerId;
        private BigDecimal initialPrice;
        private BigDecimal agreedPrice;
        private NegotiationStatus status;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MessageResponse {
        private Long id;
        private Long roomId;
        private Long senderId;
        private String content;
        private LocalDateTime sentAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OfferResponse {
        private Long id;
        private Long roomId;
        private Long senderId;
        private BigDecimal offeredPrice;
        private String note;
        private OfferStatus status;
        private LocalDateTime createdAt;
    }
}