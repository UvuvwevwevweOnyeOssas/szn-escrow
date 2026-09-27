package com.szn.escrow.module.kyc.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ReviewKycRequest {

    @NotNull(message = "Approval decision is required")
    private Boolean approve;

    private String rejectionReason;
}