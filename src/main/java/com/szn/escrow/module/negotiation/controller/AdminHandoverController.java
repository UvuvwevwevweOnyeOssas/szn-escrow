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

    @PostMapping("/{roomId}/cancel")
    public ResponseEntity<String> cancelHandover(
            @PathVariable Long roomId,
            @RequestParam(required = false) String reason) {

        handoverService.cancelHandover(roomId, reason);

        SignalEventDto event = SignalEventDto.builder()
                .type(SignalEventDto.EventType.HANDOVER_CANCELLED )   // or add CANCELLED
                .roomId(roomId)
                .payload("Deal cancelled by admin. Funds returned to buyer.")
                .timestamp(LocalDateTime.now())
                .build();

        messagingTemplate.convertAndSend("/topic/room/" + roomId, event);

        return ResponseEntity.ok("Deal cancelled. Buyer's funds have been unfrozen.");
    }

    @GetMapping("/stats")
    public ResponseEntity<PlatformStatsResponse> getPlatformStats() {
        return ResponseEntity.ok(handoverService.getPlatformStats());
    }
}