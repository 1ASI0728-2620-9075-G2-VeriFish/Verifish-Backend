package io.github.rafaviv.yakubackend.telemetry.interfaces.rest;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.rafaviv.yakubackend.equipment.interfaces.acl.EquipmentContextFacade;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import io.github.rafaviv.yakubackend.shared.security.FarmAccessGuard;
import io.github.rafaviv.yakubackend.shared.security.InvalidReadingSignatureException;
import io.github.rafaviv.yakubackend.telemetry.application.internal.ReadingSignatureValidator;
import io.github.rafaviv.yakubackend.telemetry.application.internal.commandservices.TelemetryCommandService;
import io.github.rafaviv.yakubackend.telemetry.application.internal.queryservices.TelemetryQueryService;
import io.github.rafaviv.yakubackend.telemetry.application.outboundservices.acl.ExternalEquipmentService;
import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.MeasurementAggregate;
import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.SensorReading;
import io.github.rafaviv.yakubackend.telemetry.domain.model.commands.ProcessGroupedTelemetryCommand;
import io.github.rafaviv.yakubackend.telemetry.domain.model.queries.GetHistoricalDataQuery;
import io.github.rafaviv.yakubackend.telemetry.domain.model.queries.GetPondStatusQuery;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.TimeFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/telemetry")
@Tag(name = "Telemetry", description = "Telemetry ingestion and pond monitoring endpoints")
public class TelemetryController {

    private static final Logger LOGGER = LoggerFactory.getLogger(TelemetryController.class);

    private final TelemetryQueryService telemetryQueryService;
    private final TelemetryCommandService telemetryCommandService;
    private final ExternalEquipmentService externalEquipmentService;
    private final FarmAccessGuard farmAccessGuard;
    private final ReadingSignatureValidator readingSignatureValidator;
    private final ObjectMapper objectMapper;
    private final EquipmentContextFacade equipmentContextFacade;

    public TelemetryController(TelemetryQueryService telemetryQueryService,
                               TelemetryCommandService telemetryCommandService,
                               ExternalEquipmentService externalEquipmentService,
                               FarmAccessGuard farmAccessGuard,
                               ReadingSignatureValidator readingSignatureValidator,
                               ObjectMapper objectMapper,
                               EquipmentContextFacade equipmentContextFacade) {
        this.telemetryQueryService = telemetryQueryService;
        this.telemetryCommandService = telemetryCommandService;
        this.externalEquipmentService = externalEquipmentService;
        this.farmAccessGuard = farmAccessGuard;
        this.readingSignatureValidator = readingSignatureValidator;
        this.objectMapper = objectMapper;
        this.equipmentContextFacade = equipmentContextFacade;
    }

    @GetMapping("/ponds/{pondId}/status")
    @Operation(summary = "Get current telemetry status for a pond")
    public ResponseEntity<List<SensorReading>> getPondStatus(@PathVariable Long pondId) {
        Optional<Long> pondFarmId = externalEquipmentService.getFarmIdByPondId(pondId);
        if (pondFarmId.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        farmAccessGuard.requirePondAccess(pondFarmId.get(),
                externalEquipmentService.getAssignedOperatorIdByPondId(pondId).orElse(null));

        List<SensorReading> readings = telemetryQueryService.handle(new GetPondStatusQuery(pondId));
        if (readings == null || readings.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(readings);
    }

    @GetMapping("/ponds/{pondId}/historical")
    @Operation(summary = "Get historical aggregated telemetry data for a pond")
    public ResponseEntity<List<MeasurementAggregate>> getHistoricalData(
            @PathVariable Long pondId,
            @RequestParam(defaultValue = "WEEKLY") String timeFilter) {
        Optional<Long> pondFarmId = externalEquipmentService.getFarmIdByPondId(pondId);
        if (pondFarmId.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        farmAccessGuard.requirePondAccess(pondFarmId.get(),
                externalEquipmentService.getAssignedOperatorIdByPondId(pondId).orElse(null));

        try {
            TimeFilter filter = TimeFilter.valueOf(timeFilter.toUpperCase());
            List<MeasurementAggregate> aggregates = telemetryQueryService.handle(new GetHistoricalDataQuery(pondId, filter));
            return ResponseEntity.ok(aggregates);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/manual-ingest")
    @Operation(summary = "Ingest grouped telemetry readings signed with farm HMAC-SHA256")
    public ResponseEntity<String> manualIngest(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Grouped telemetry payload",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ProcessGroupedTelemetryCommand.class)
                    )
            )
            @RequestBody(required = false) String rawBody,
            @RequestHeader(value = "X-Farm-Id", required = false) String farmIdHeader,
            @RequestHeader(value = "X-Signature", required = false) String signature) {
        Long farmId = parseFarmId(farmIdHeader);
        if (farmId == null || signature == null || signature.isBlank()
                || rawBody == null || !readingSignatureValidator.isValid(farmId, rawBody, signature)) {
            LOGGER.warn("Rejected telemetry ingest due to missing or invalid HMAC signature for farmId={}", farmId);
            throw new InvalidReadingSignatureException("Invalid or missing HMAC signature");
        }

        JsonNode body;
        ProcessGroupedTelemetryCommand command;
        try {
            body = objectMapper.readTree(rawBody);
            if (body == null || !body.isObject()) {
                throw new IllegalArgumentException("The body must be a JSON object");
            }
            command = objectMapper.treeToValue(body, ProcessGroupedTelemetryCommand.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid telemetry payload");
        }
        if (command.deviceId() == null || command.deviceId().isBlank()) {
            throw new IllegalArgumentException("deviceId is required");
        }
        if (command.temperature() == null && command.turbidity() == null
                && command.ica() == null && command.ph() == null) {
            throw new IllegalArgumentException("At least one reading is required");
        }
        LocalDateTime measuredAt = parseMeasuredAt(body);
        Long pondId = equipmentContextFacade.getPondIdByDeviceId(farmId, command.deviceId());
        telemetryCommandService.handle(command, pondId, measuredAt);
        return ResponseEntity.ok("Telemetry ingested successfully");
    }

    /**
     * Returns the measurement time in UTC. Without it, or when the sender's clock is ahead, the arrival
     * time is used.
     */
    private LocalDateTime parseMeasuredAt(JsonNode body) {
        LocalDateTime now = LocalDateTime.now();
        if (!body.hasNonNull("measuredAt")) {
            return now;
        }
        try {
            Instant measuredAt = Instant.parse(body.get("measuredAt").asText());
            if (measuredAt.isAfter(Instant.now().plusSeconds(300))) {
                return now;
            }
            // The application runs in UTC, see YakuBackendApplication.
            return LocalDateTime.ofInstant(measuredAt, ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("measuredAt must be an ISO-8601 UTC timestamp");
        }
    }

    private Long parseFarmId(String farmIdHeader) {
        if (farmIdHeader == null || farmIdHeader.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(farmIdHeader.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
