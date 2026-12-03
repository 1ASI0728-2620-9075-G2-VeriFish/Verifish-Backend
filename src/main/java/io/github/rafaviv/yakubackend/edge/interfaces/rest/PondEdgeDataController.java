package io.github.rafaviv.yakubackend.edge.interfaces.rest;

import io.github.rafaviv.yakubackend.edge.application.DeviceCommandService;
import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.PhForecast;
import io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories.PhForecastRepository;
import io.github.rafaviv.yakubackend.edge.interfaces.rest.resources.EdgeCommandResources.PondCommand;
import io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException;
import io.github.rafaviv.yakubackend.shared.security.FarmAccessGuard;
import io.github.rafaviv.yakubackend.telemetry.application.outboundservices.acl.ExternalEquipmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Data produced through the Edge, read by the users of the farm. */
@RestController
@RequestMapping("/api/v1/ponds/{pondId}")
@Tag(name = "Pond orders and forecasts")
public class PondEdgeDataController {

    private final DeviceCommandService commandService;
    private final PhForecastRepository forecastRepository;
    private final ExternalEquipmentService externalEquipmentService;
    private final FarmAccessGuard farmAccessGuard;

    public PondEdgeDataController(DeviceCommandService commandService, PhForecastRepository forecastRepository,
                                  ExternalEquipmentService externalEquipmentService,
                                  FarmAccessGuard farmAccessGuard) {
        this.commandService = commandService;
        this.forecastRepository = forecastRepository;
        this.externalEquipmentService = externalEquipmentService;
        this.farmAccessGuard = farmAccessGuard;
    }

    @GetMapping("/commands")
    @Operation(summary = "Latest actuator orders of a pond")
    public List<PondCommand> commands(@PathVariable Long pondId) {
        requireAccess(pondId);
        return commandService.recentForPond(pondId).stream().map(PondCommand::from).toList();
    }

    @GetMapping("/forecast")
    @Operation(summary = "Latest pH forecast of a pond")
    public Map<String, Object> forecast(@PathVariable Long pondId) {
        requireAccess(pondId);
        return forecastRepository.findFirstByPondIdOrderByMeasuredAtDescIdDesc(pondId)
                .map(this::toBody)
                .orElseGet(() -> Map.of("status", "NO_DATA"));
    }

    private Map<String, Object> toBody(PhForecast f) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "OK");
        body.put("measuredAt", f.getMeasuredAt().toString());
        body.put("observedPh", f.getObservedPh());
        body.put("predictedPh", f.getPredictedPh());
        body.put("targetAt", f.getTargetAt() != null ? f.getTargetAt().toString() : null);
        body.put("limit", f.getLimitValue());
        body.put("limitType", f.getLimitType());
        body.put("preventive", f.isPreventive());
        body.put("modelVersion", f.getModelVersion());
        return body;
    }

    private void requireAccess(Long pondId) {
        Long farmId = externalEquipmentService.getFarmIdByPondId(pondId)
                .orElseThrow(() -> new ResourceNotFoundException("Pond not found: " + pondId));
        farmAccessGuard.requirePondAccess(farmId,
                externalEquipmentService.getAssignedOperatorIdByPondId(pondId).orElse(null));
    }
}
