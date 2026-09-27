package com.szn.escrow.module.kyc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

@Data
public class SubmitKycRequest {

    @NotBlank(message = "Full name is required")
    private String fullName;

    @NotBlank(message = "ID number is required")
    private String idNumber;

    @NotNull(message = "ID front image is required")
    private MultipartFile idFrontImage;

    @NotNull(message = "ID back image is required")
    private MultipartFile idBackImage;

    @NotNull(message = "Selfie image is required")
    private MultipartFile selfieImage;
}