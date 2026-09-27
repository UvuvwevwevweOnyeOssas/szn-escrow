package com.szn.escrow.module.kyc.dto;

import com.szn.escrow.module.kyc.entity.SellerKyc.KycStatus;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class KycResponse {
    private Long id;
    private Long userId;
    private String username;
    private String fullName;
    private String idNumber;
    private String idFrontImageUrl;
    private String idBackImageUrl;
    private String selfieImageUrl;
    private KycStatus status;
    private String rejectionReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}