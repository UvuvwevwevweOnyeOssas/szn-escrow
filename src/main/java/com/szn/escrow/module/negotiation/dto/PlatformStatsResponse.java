package com.szn.escrow.module.negotiation.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlatformStatsResponse {

    private long totalCompletedDeals;
    private BigDecimal totalTradedVolume;
    private BigDecimal platformCommissionRate;
    private BigDecimal totalPlatformRevenue;
}

