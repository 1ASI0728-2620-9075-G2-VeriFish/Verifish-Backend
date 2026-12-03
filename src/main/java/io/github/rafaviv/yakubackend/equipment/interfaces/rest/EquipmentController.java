package io.github.rafaviv.yakubackend.equipment.interfaces.rest;

import io.github.rafaviv.yakubackend.equipment.domain.model.queries.GetPondsByAssignedOperatorIdQuery;
import org.springframework.security.access.prepost.PreAuthorize;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment;
import io.github.rafaviv.yakubackend.equipment.domain.model.queries.GetEquipmentByFarmIdQuery;
import io.github.rafaviv.yakubackend.equipment.domain.model.queries.GetEquipmentByIdQuery;
import io.github.rafaviv.yakubackend.equipment.domain.model.queries.GetPondByIdQuery;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.EquipmentType;
import io.github.rafaviv.yakubackend.equipment.domain.services.EquipmentCommandService;
import io.github.rafaviv.yakubackend.equipment.domain.services.EquipmentQueryService;
import io.github.rafaviv.yakubackend.equipment.domain.services.PondQueryService;
import io.github.rafaviv.yakubackend.equipment.interfaces.rest.transform.RegisterEquipmentResource;
import io.github.rafaviv.yakubackend.equipment.interfaces.rest.transform.RegisterIoTDeviceResource;
import io.github.rafaviv.yakubackend.shared.security.FarmAccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/equipment")
@Tag(name = "Equipment", description = "Equipment and IoT device management endpoints")
public class EquipmentController {

    private final EquipmentCommandService equipmentCommandService;
    private final EquipmentQueryService equipmentQueryService;
    private final PondQueryService pondQueryService;
    private final FarmAccessGuard farmAccessGuard;

    public EquipmentController(EquipmentCommandService equipmentCommandService,
                               EquipmentQueryService equipmentQueryService,
                               PondQueryService pondQueryService,
                               FarmAccessGuard farmAccessGuard) {
        this.equipmentCommandService = equipmentCommandService;
        this.equipmentQueryService = equipmentQueryService;
        this.pondQueryService = pondQueryService;
        this.farmAccessGuard = farmAccessGuard;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register a single sensor or actuator")
    public ResponseEntity<?> registerEquipment(@RequestBody RegisterEquipmentResource resource) {
        farmAccessGuard.requireSameFarm(resource.farmId());
        try {
            var equipment = equipmentCommandService.registerEquipment(
                    EquipmentType.valueOf(resource.type().toUpperCase()), resource.name(), resource.physicalCode(),
                    resource.farmId());
            if (equipment.isEmpty()) {
                return ResponseEntity.badRequest().build();
            }
            return ResponseEntity.status(HttpStatus.CREATED).body(equipment.get());
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping("/iot-device")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register an IoT device node (2 pumps and 3 sensors: temperature, turbidity and pH)")
    public ResponseEntity<?> registerIoTDevice(@RequestBody RegisterIoTDeviceResource resource) {
        farmAccessGuard.requireSameFarm(resource.farmId());
        try {
            var equipments = equipmentCommandService.registerIoTDevice(resource.deviceId(), resource.deviceName(),
                    resource.farmId());
            if (equipments.isEmpty()) {
                return ResponseEntity.badRequest().build();
            }
            return ResponseEntity.status(HttpStatus.CREATED).body(equipments);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
        }
    }

    @PostMapping("/{equipmentId}/link/{pondId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Link an equipment item (or full IoT node) to a pond")
    public ResponseEntity<?> linkEquipmentToPond(@PathVariable Long equipmentId, @PathVariable Long pondId) {
        var equipmentOpt = equipmentQueryService.handle(new GetEquipmentByIdQuery(equipmentId));
        if (equipmentOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        var pondOpt = pondQueryService.handle(new GetPondByIdQuery(pondId));
        if (pondOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        farmAccessGuard.requireSameFarm(equipmentOpt.get().getFarmId());
        farmAccessGuard.requireSameFarm(pondOpt.get().getFarmId());

        var equipment = equipmentCommandService.linkEquipmentToPond(equipmentId, pondId);
        if (equipment.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(equipment.get());
    }

    @GetMapping
    @Operation(summary = "List equipment belonging to the current farm")
    public ResponseEntity<List<Equipment>> getAllEquipment(
            @RequestParam(required = false) Long farmId) {
        Long currentFarmId = farmAccessGuard.requireCurrentFarmId();
        if (farmId != null) {
            farmAccessGuard.requireSameFarm(farmId);
        }
        var equipment = equipmentQueryService.handle(new GetEquipmentByFarmIdQuery(currentFarmId));
        if (farmAccessGuard.isLimitedToAssignedPonds()) {
            var ownPondIds = pondQueryService
                    .handle(new GetPondsByAssignedOperatorIdQuery(farmAccessGuard.currentUserId()))
                    .stream().map(pond -> pond.getId()).collect(java.util.stream.Collectors.toSet());
            equipment = equipment.stream()
                    .filter(e -> e.getPondId() != null && ownPondIds.contains(e.getPondId()))
                    .toList();
        }
        return ResponseEntity.ok(equipment);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getEquipmentById(@PathVariable Long id) {
        Optional<Equipment> equipment = equipmentQueryService.handle(new GetEquipmentByIdQuery(id));
        if (equipment.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Equipment not found with id: " + id);
        }
        requireEquipmentAccess(equipment.get());
        return ResponseEntity.ok(equipment.get());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteEquipment(@PathVariable Long id) {
        Optional<Equipment> equipment = equipmentQueryService.handle(new GetEquipmentByIdQuery(id));
        if (equipment.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        farmAccessGuard.requireSameFarm(equipment.get().getFarmId());
        try {
            equipmentCommandService.deleteEquipment(id);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/{equipmentId}/command")
    @Operation(summary = "Queue an activation order that the farm Edge will pick up")
    public ResponseEntity<?> executeRemoteCommand(@PathVariable Long equipmentId) {
        Optional<Equipment> equipment = equipmentQueryService.handle(new GetEquipmentByIdQuery(equipmentId));
        if (equipment.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        requireEquipmentAccess(equipment.get());
        try {
            var command = equipmentCommandService.executeRemoteCommand(equipmentId);
            return ResponseEntity.ok(java.util.Map.of(
                    "commandId", command.getCommandId(),
                    "status", command.getStatus().name()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    /** Operators only reach equipment installed in their assigned ponds. */
    private void requireEquipmentAccess(io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment equipment) {
        farmAccessGuard.requireSameFarm(equipment.getFarmId());
        if (!farmAccessGuard.isLimitedToAssignedPonds()) {
            return;
        }
        var assignedOperatorId = equipment.getPondId() == null ? null : pondQueryService
                .handle(new GetPondByIdQuery(equipment.getPondId()))
                .map(pond -> pond.getAssignedOperatorId())
                .orElse(null);
        farmAccessGuard.requirePondAccess(equipment.getFarmId(), assignedOperatorId);
    }
}
