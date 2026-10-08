package com.szn.escrow.module.wallet.dto;

import com.szn.escrow.module.wallet.entity.WithdrawalRequest.PaymentProvider;
import com.szn.escrow.module.wallet.entity.WithdrawalRequest.WithdrawalStatus;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class WithdrawalResponse {
    private Long id;
    private Long userId;
    private BigDecimal amount;
    private PaymentProvider paymentProvider;
    private String accountNumber;
    private String accountName;
    private WithdrawalStatus status;
    private String adminTransactionRef;
    private String rejectionReason;
    private String adminProofUrl;
    private LocalDateTime createdAt;
}