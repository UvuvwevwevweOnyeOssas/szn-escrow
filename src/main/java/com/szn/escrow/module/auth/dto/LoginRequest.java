package com.szn.escrow.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginRequest {

    @NotBlank(message = "Username, email, or phone number is required")
    private String phoneNumberOrUsername;

    @NotBlank(message = "Password is required")
    private String password;
}