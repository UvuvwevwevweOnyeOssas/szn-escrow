package com.szn.escrow.module.wallet.dto;

import com.szn.escrow.module.wallet.entity.WithdrawalRequest.PaymentProvider;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class CreateWithdrawalRequest {

    @NotNull(message = "Amount is required")
    @DecimalMin(value = "5000.00", message = "Minimum withdrawal amount is 5000 MMK")
    private BigDecimal amount;

    @NotNull(message = "Payment provider is required")
    private PaymentProvider paymentProvider;

    @NotBlank(message = "Account number is required")
    private String accountNumber;

    @NotBlank(message = "Account name is required")
    private String accountName;
}