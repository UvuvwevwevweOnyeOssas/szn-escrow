package com.szn.escrow.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ResendCodeRequest {
    @NotBlank(message = "Email or phone number is required")
    private String emailOrPhone;
}