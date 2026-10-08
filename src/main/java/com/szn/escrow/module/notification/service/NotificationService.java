package com.szn.escrow.module.notification.service;

import com.szn.escrow.module.auth.entity.Role;
import com.szn.escrow.module.auth.entity.User;
import com.szn.escrow.module.auth.repository.UserRepository;
import com.szn.escrow.module.notification.dto.NotificationResponse;
import com.szn.escrow.module.notification.entity.Notification;
import com.szn.escrow.module.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @Transactional
    public NotificationResponse create(
            Long userId,
            String type,
            String title,
            String body,
            String link) {

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));

        Notification notification = Notification.builder()
                .user(user)
                .type(type)
                .title(title)
                .body(body)
                .link(link)
                .read(false)
                .build();

        Notification saved = notificationRepository.save(notification);
        NotificationResponse response = mapToResponse(saved);

        // ⚠️ Never let a broadcast failure break the caller's transaction
        try {
            messagingTemplate.convertAndSend(
                    "/topic/user/" + userId + "/notifications",
                    response
            );
        } catch (Exception e) {
            log.error("Failed to push notification to user {}: {}", userId, e.getMessage(), e);
        }

        return response;
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> getMyNotifications(Long userId, Pageable pageable) {
        return notificationRepository
                .findByUserIdOrderByCreatedAtDesc(userId, pageable)
                .map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public long getUnreadCount(Long userId) {
        return notificationRepository.countByUserIdAndReadFalse(userId);
    }

    @Transactional
    public void markAllRead(Long userId) {
        notificationRepository.markAllReadByUserId(userId);
    }

    @Transactional
    public void markRead(Long userId, Long notificationId) {
        Notification n = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new IllegalArgumentException("Notification not found"));

        if (!n.getUser().getId().equals(userId)) {
            throw new IllegalStateException("Not your notification");
        }

        n.setRead(true);
        notificationRepository.save(n);
    }

    private NotificationResponse mapToResponse(Notification n) {
        return NotificationResponse.builder()
                .id(n.getId())
                .type(n.getType())
                .title(n.getTitle())
                .body(n.getBody())
                .link(n.getLink())
                .read(n.isRead())
                .createdAt(n.getCreatedAt())
                .build();
    }

    @Transactional
    public void notifyAdmins(String type, String title, String body, String link) {
        List<User> admins = userRepository.findByRole(Role.ROLE_ADMIN);
        if (admins.isEmpty()) {
            log.warn("notifyAdmins called but no admin users found");
            return;
        }
        for (User admin : admins) {
            try {
                create(admin.getId(), type, title, body, link);
            } catch (Exception e) {
                log.warn("Failed to notify admin {}: {}", admin.getId(), e.getMessage());
            }
        }
    }

}