package com.szn.escrow.common.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Value("${app.file.upload-dir:uploads/listings}")
    private String listingUploadDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path listingPath = Paths.get(listingUploadDir).toAbsolutePath();

        // Only listing images are served statically.
        // KYC documents are served via SellerKycController (with ownership/admin check).
        registry.addResourceHandler("/uploads/listings/**")
                .addResourceLocations("file:" + listingPath + "/");
    }
}