package com.szn.escrow.module.negotiation.controller;

import com.szn.escrow.module.negotiation.dto.PlatformStatsResponse;
import com.szn.escrow.module.negotiation.dto.SignalEventDto;
import com.szn.escrow.module.negotiation.service.HandoverService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/admin/handover")
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
@RequiredArgsConstructor
public class AdminHandoverController {

    private final HandoverService handoverService;
    private final SimpMessagingTemplate messagingTemplate;

    @GetMapping("/{roomId}/credentials")
    public ResponseEntity<String> getDecryptedCredentials(@PathVariable Long roomId) {
        return ResponseEntity.ok(handoverService.getDecryptedCredentialsForAdmin(roomId));
    }

    @PostMapping("/{roomId}/complete")
    public ResponseEntity<String> completeHandover(@PathVariable Long roomId) {
        handoverService.completeHandoverAndSettle(roomId);

        SignalEventDto event = SignalEventDto.builder()
                .type(SignalEventDto.EventType.HANDOVER_COMPLETED)
                .roomId(roomId)
                .payload("Handover completed by Admin. Trade finalized.")
                .timestamp(LocalDateTime.now())
                .build();

        messagingTemplate.convertAndSend("/topic/room/" + roomId, event);

        return ResponseEntity.ok("Handover completed successfully. Funds disbursed to seller minus 8% platform fee.");
    }

    @GetMapping("/stats")
    public ResponseEntity<PlatformStatsResponse> getPlatformStats() {
        return ResponseEntity.ok(handoverService.getPlatformStats());
    }
}