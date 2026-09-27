package com.szn.escrow.module.wallet.dto;

import com.szn.escrow.module.wallet.entity.TopUpRequest.PaymentProvider;
import com.szn.escrow.module.wallet.entity.TopUpRequest.TopUpStatus;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class TopUpResponse {
    private Long id;
    private Long userId;
    private String refCode;
    private BigDecimal amount;
    private PaymentProvider paymentProvider;
    private String transactionId;
    private String paymentProofUrl;
    private TopUpStatus status;
    private String rejectionReason;
    private LocalDateTime createdAt;
}