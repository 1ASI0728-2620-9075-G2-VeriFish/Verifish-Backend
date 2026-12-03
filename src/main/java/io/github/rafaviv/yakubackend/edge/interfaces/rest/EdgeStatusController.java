package io.github.rafaviv.yakubackend.edge.interfaces.rest;

import io.github.rafaviv.yakubackend.edge.application.EdgeConnectionService;
import io.github.rafaviv.yakubackend.shared.security.FarmAccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/farms/{farmId}/edge-status")
@Tag(name = "Edge status")
public class EdgeStatusController {

    private final EdgeConnectionService connectionService;
    private final FarmAccessGuard farmAccessGuard;

    public EdgeStatusController(EdgeConnectionService connectionService, FarmAccessGuard farmAccessGuard) {
        this.connectionService = connectionService;
        this.farmAccessGuard = farmAccessGuard;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Last contact of the farm Edge")
    public Map<String, Object> status(@PathVariable Long farmId) {
        farmAccessGuard.requireSameFarm(farmId);
        Instant lastSeenAt = connectionService.lastSeenAt(farmId).orElse(null);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("connected", connectionService.isConnected(lastSeenAt));
        body.put("lastSeenAt", lastSeenAt != null ? lastSeenAt.toString() : null);
        return body;
    }
}
