package com.szn.escrow.module.listing.dto;

import jakarta.validation.constraints.*;
import lombok.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CreateListingRequest {

    @NotBlank(message = "Title is required")
    @Size(max = 100, message = "Title cannot exceed 100 characters")
    private String title;

    @NotBlank(message = "Game name is required")
    private String gameName;

    @NotBlank(message = "Platform is required")
    private String platform;

    private String description;

    @NotNull(message = "Price is required")
    @DecimalMin(value = "1.00", message = "Price must be at least 1.00")
    private BigDecimal price;

    @NotBlank(message = "Game account ID is required")
    @Size(max = 100, message = "Game account ID is too long")
    private String gameAccountId;

    @NotBlank(message = "Verification code is required")
    private String verificationCode;

    @NotEmpty(message = "At least one image is required")
    private List<MultipartFile> images;
}