package com.szn.escrow.module.negotiation.service;

import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

@Service
public class ChatFilterService {

    // Matches various local and international phone number formats
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(\\+?\\d{1,4}[\\s.-]?)?(\\(?\\d{2,4}\\)?[\\s.-]?)?\\d{3,4}[\\s.-]?\\d{3,4}",
            Pattern.CASE_INSENSITIVE
    );

    // Matches standard http, https, and www web links
    private static final Pattern URL_PATTERN = Pattern.compile(
            "(https?://|www\\.)[-a-zA-Z0-9@:%._\\+~#=]{1,256}\\.[a-zA-Z0-0()]{1,6}\\b([-a-zA-Z0-9()@:%_\\+.~#?&//=]*)",
            Pattern.CASE_INSENSITIVE
    );

    // Matches common off-platform communication tags and handles
    private static final Pattern SOCIAL_HANDLES_PATTERN = Pattern.compile(
            "(telegram|discord|viber|whatsapp|fb|facebook|line|t\\.me)[:\\s@]+[a-zA-Z0-9_.-]+",
            Pattern.CASE_INSENSITIVE
    );

    private static final String REDACTED_PHONE = "[REDACTED PHONE]";
    private static final String REDACTED_URL = "[REDACTED LINK]";
    private static final String REDACTED_SOCIAL = "[REDACTED SOCIAL]";

    /**
     * Sanitizes raw chat content by stripping out forbidden contact vectors.
     */
    public String filterMessage(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            return rawContent;
        }

        // 1. Redact Web URLs
        String sanitized = URL_PATTERN.matcher(rawContent).replaceAll(REDACTED_URL);

        // 2. Redact Social Media Tags/Handles
        sanitized = SOCIAL_HANDLES_PATTERN.matcher(sanitized).replaceAll(REDACTED_SOCIAL);

        // 3. Redact Phone Numbers
        sanitized = PHONE_PATTERN.matcher(sanitized).replaceAll(REDACTED_PHONE);

        return sanitized;
    }
}