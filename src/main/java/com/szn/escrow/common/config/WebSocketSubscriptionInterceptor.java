package com.szn.escrow.common.config;

import com.szn.escrow.module.negotiation.repository.NegotiationRoomRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class WebSocketSubscriptionInterceptor implements ChannelInterceptor {

    private final NegotiationRoomRepository roomRepository;

    private static final Pattern SUBSCRIBE_ROOM_PATTERN = Pattern.compile("^/topic/room/(\\d+)$");
    private static final Pattern SEND_ROOM_PATTERN = Pattern.compile("^/app/room/(\\d+)/(message|signal)$");
    private static final Pattern USER_NOTIFICATION_PATTERN = Pattern.compile("^/topic/user/(\\d+)/notifications$");

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

        if (accessor != null) {
            StompCommand command = accessor.getCommand();
            String destination = accessor.getDestination();

            if (destination != null && (StompCommand.SUBSCRIBE.equals(command) || StompCommand.SEND.equals(command))) {
                Authentication auth = (Authentication) accessor.getUser();

                if (auth == null || !auth.isAuthenticated()) {
                    throw new AccessDeniedException("User must be authenticated for WebSocket actions.");
                }

                Long authenticatedUserId;
                try {
                    authenticatedUserId = Long.parseLong(auth.getName());
                } catch (NumberFormatException e) {
                    log.error("Unable to parse user ID from principal: {}", auth.getName());
                    throw new AccessDeniedException("Invalid principal context.");
                }

                boolean isAdmin = auth.getAuthorities().stream()
                        .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

                // 1. Check Personal Notifications Channel Subscription
                Matcher notiMatcher = USER_NOTIFICATION_PATTERN.matcher(destination);
                if (notiMatcher.matches()) {
                    Long targetUserId = Long.parseLong(notiMatcher.group(1));
                    if (!isAdmin && !authenticatedUserId.equals(targetUserId)) {
                        log.warn("User [{}] attempted unauthorized subscription to user [{}] notifications", authenticatedUserId, targetUserId);
                        throw new AccessDeniedException("Access denied to notification channel.");
                    }
                    return message;
                }

                // 2. Check Room Subscriptions & Outbound Message/Signal Sends
                Long roomId = extractRoomId(destination);
                if (roomId != null) {
                    if (isAdmin) {
                        return message;
                    }

                    boolean isParticipant = roomRepository.findById(roomId)
                            .map(r -> r.getBuyerId().equals(authenticatedUserId) || r.getSellerId().equals(authenticatedUserId))
                            .orElse(false);

                    if (!isParticipant) {
                        log.warn("User [{}] denied STOMP [{}] action on room {}", authenticatedUserId, command, roomId);
                        throw new AccessDeniedException("Access denied to room: " + roomId);
                    }
                }
            }
        }
        return message;
    }

    private Long extractRoomId(String destination) {
        Matcher subMatcher = SUBSCRIBE_ROOM_PATTERN.matcher(destination);
        if (subMatcher.matches()) {
            return Long.parseLong(subMatcher.group(1));
        }

        Matcher sendMatcher = SEND_ROOM_PATTERN.matcher(destination);
        if (sendMatcher.matches()) {
            return Long.parseLong(sendMatcher.group(1));
        }

        return null;
    }
}