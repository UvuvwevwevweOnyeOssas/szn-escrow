package com.szn.escrow.common.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class FileStorageService {

    private static final Set<String> ALLOWED_CONTENT_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp");
    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024; // 10MB

    private final Path listingStorageLocation;
    private final Path kycStorageLocation;
    private final Path proofStorageLocation;

    public FileStorageService(
            @Value("${app.file.upload-dir:uploads/listings}") String uploadDir,
            @Value("${app.file.kyc-upload-dir:uploads/kyc}") String kycUploadDir,
            @Value("${app.file.proof-upload-dir:uploads/proofs}") String proofUploadDir) {

        this.listingStorageLocation = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.kycStorageLocation = Paths.get(kycUploadDir).toAbsolutePath().normalize();
        this.proofStorageLocation = Paths.get(proofUploadDir).toAbsolutePath().normalize();

        try {
            Files.createDirectories(this.listingStorageLocation);
            Files.createDirectories(this.kycStorageLocation);
            Files.createDirectories(this.proofStorageLocation);
        } catch (IOException ex) {
            throw new RuntimeException("Could not create directories for upload storage.", ex);
        }
    }

    public List<String> storeListingImages(List<MultipartFile> files) {
        return storeImages(files, this.listingStorageLocation, "/uploads/listings/");
    }

    public List<String> storeKycImages(List<MultipartFile> files) {
        return storeImages(files, this.kycStorageLocation, "/uploads/kyc/");
    }

    public List<String> storePaymentProofImages(List<MultipartFile> files) {
        return storeImages(files, this.proofStorageLocation, "/uploads/proofs/");
    }

    private List<String> storeImages(List<MultipartFile> files, Path storageLocation, String urlPrefix) {
        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("At least one image file is required.");
        }

        List<String> imageUrls = new ArrayList<>();

        for (MultipartFile file : files) {
            validateFile(file);

            String originalFilename = file.getOriginalFilename();
            String extension = (originalFilename != null && originalFilename.contains("."))
                    ? originalFilename.substring(originalFilename.lastIndexOf("."))
                    : ".jpg";

            String fileName = UUID.randomUUID().toString() + extension;

            try {
                Path targetLocation = storageLocation.resolve(fileName);
                Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);

                String fileUrl = urlPrefix + fileName;
                imageUrls.add(fileUrl);
            } catch (IOException ex) {
                throw new RuntimeException("Could not store file " + originalFilename + ". Please try again!", ex);
            }
        }

        return imageUrls;
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Failed to store empty file.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("File size exceeds maximum allowed limit of 10MB.");
        }
        if (!ALLOWED_CONTENT_TYPES.contains(file.getContentType())) {
            throw new IllegalArgumentException("Only JPG, PNG, and WEBP image formats are supported.");
        }
    }
}