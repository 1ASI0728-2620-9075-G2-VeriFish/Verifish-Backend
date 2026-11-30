package io.github.rafaviv.yakubackend.equipment.interfaces.rest;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.MaintenanceRecord;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Pond;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.MaintenanceType;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.MaintenanceRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.PondRepository;
import io.github.rafaviv.yakubackend.equipment.interfaces.rest.resources.MaintenanceResources.Maintenance;
import io.github.rafaviv.yakubackend.equipment.interfaces.rest.resources.MaintenanceResources.RecordMaintenance;
import io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException;
import io.github.rafaviv.yakubackend.shared.security.FarmAccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/ponds/{pondId}/maintenance")
@Tag(name = "Pond maintenance")
@PreAuthorize("hasRole('ADMIN') or hasRole('OPERATOR')")
public class PondMaintenanceController {

    /** Tolerated difference between the clock of the phone and the server. */
    private static final Duration CLOCK_TOLERANCE = Duration.ofMinutes(5);

    private final MaintenanceRepository maintenanceRepository;
    private final PondRepository pondRepository;
    private final FarmAccessGuard farmAccessGuard;

    public PondMaintenanceController(MaintenanceRepository maintenanceRepository, PondRepository pondRepository,
                                     FarmAccessGuard farmAccessGuard) {
        this.maintenanceRepository = maintenanceRepository;
        this.pondRepository = pondRepository;
        this.farmAccessGuard = farmAccessGuard;
    }

    @PostMapping
    @Operation(summary = "Register a maintenance done on a pond")
    public ResponseEntity<Maintenance> register(@PathVariable Long pondId, @RequestBody RecordMaintenance body) {
        requireAccess(pondId);
        Instant now = Instant.now();
        Instant performedAt = body.performedAt() == null ? now : parseInstant(body.performedAt());
        if (performedAt.isAfter(now.plus(CLOCK_TOLERANCE))) {
            throw new IllegalArgumentException("performedAt cannot be in the future");
        }
        MaintenanceRecord saved = maintenanceRepository.save(new MaintenanceRecord(pondId,
                farmAccessGuard.currentUserId(), parseType(body.type()), body.notes(), performedAt));
        return ResponseEntity.status(HttpStatus.CREATED).body(Maintenance.from(saved));
    }

    @GetMapping
    @Operation(summary = "Maintenance history of a pond, newest first")
    public List<Maintenance> history(@PathVariable Long pondId) {
        requireAccess(pondId);
        return maintenanceRepository.findByPondIdOrderByPerformedAtDescIdDesc(pondId).stream()
                .map(Maintenance::from)
                .toList();
    }

    private void requireAccess(Long pondId) {
        Pond pond = pondRepository.findById(pondId)
                .orElseThrow(() -> new ResourceNotFoundException("Pond not found: " + pondId));
        farmAccessGuard.requirePondAccess(pond.getFarmId(), pond.getAssignedOperatorId());
    }

    private MaintenanceType parseType(String value) {
        try {
            return MaintenanceType.valueOf(String.valueOf(value).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("type must be WATER_CHANGE, FILTER_CLEANING or OTHER");
        }
    }

    private Instant parseInstant(String value) {
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("performedAt must be an ISO-8601 UTC timestamp");
        }
    }
}
