package com.szn.escrow.module.wallet.dto;

import com.szn.escrow.module.wallet.entity.TopUpRequest.PaymentProvider;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;

@Data
public class CreateTopUpRequest {

    @NotNull(message = "Amount is required")
    @DecimalMin(value = "1000.00", message = "Minimum top-up amount is 1000 MMK")
    private BigDecimal amount;

    @NotNull(message = "Payment provider is required")
    private PaymentProvider paymentProvider;

    @NotBlank(message = "Transaction ID is required")
    private String transactionId;

    @NotNull(message = "Payment proof image is required")
    private MultipartFile paymentProof;
}