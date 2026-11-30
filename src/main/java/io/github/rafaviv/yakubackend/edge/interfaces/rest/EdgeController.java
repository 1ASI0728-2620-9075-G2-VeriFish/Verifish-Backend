package io.github.rafaviv.yakubackend.edge.interfaces.rest;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.rafaviv.yakubackend.edge.application.DeviceCommandService;
import io.github.rafaviv.yakubackend.edge.application.EdgeConfigService;
import io.github.rafaviv.yakubackend.edge.application.EdgeRequestAuthenticator;
import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.PhForecast;
import io.github.rafaviv.yakubackend.edge.domain.model.valueobjects.CommandStatus;
import io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories.PhForecastRepository;
import io.github.rafaviv.yakubackend.edge.interfaces.rest.resources.EdgeCommandResources.CommandState;
import io.github.rafaviv.yakubackend.edge.interfaces.rest.resources.EdgeCommandResources.PendingCommand;
import io.github.rafaviv.yakubackend.edge.interfaces.rest.resources.EdgeCommandResources.PendingCommands;
import io.github.rafaviv.yakubackend.edge.interfaces.rest.resources.EdgeConfigResource;
import io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException;
import io.github.rafaviv.yakubackend.telemetry.application.outboundservices.acl.ExternalEquipmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/edge")
@Tag(name = "Edge", description = "Endpoints consumed by the farm Edge, signed with the farm token")
public class EdgeController {

    private final EdgeRequestAuthenticator authenticator;
    private final EdgeConfigService configService;
    private final DeviceCommandService commandService;
    private final PhForecastRepository forecastRepository;
    private final ExternalEquipmentService externalEquipmentService;
    private final ObjectMapper objectMapper;

    public EdgeController(EdgeRequestAuthenticator authenticator, EdgeConfigService configService,
                          DeviceCommandService commandService, PhForecastRepository forecastRepository,
                          ExternalEquipmentService externalEquipmentService, ObjectMapper objectMapper) {
        this.authenticator = authenticator;
        this.configService = configService;
        this.commandService = commandService;
        this.forecastRepository = forecastRepository;
        this.externalEquipmentService = externalEquipmentService;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/config")
    @Operation(summary = "Ponds, devices and thresholds of the farm")
    public EdgeConfigResource config(
            @RequestHeader(value = "X-Farm-Id", required = false) String farmIdHeader,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
            HttpServletRequest request) {
        Long farmId = authenticator.authenticateGet(farmIdHeader, signature, timestamp, request.getRequestURI());
        return configService.forFarm(farmId);
    }

    @GetMapping("/commands")
    @Operation(summary = "Pending actuator orders of the farm")
    public PendingCommands commands(
            @RequestHeader(value = "X-Farm-Id", required = false) String farmIdHeader,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
            HttpServletRequest request) {
        Long farmId = authenticator.authenticateGet(farmIdHeader, signature, timestamp, request.getRequestURI());
        return new PendingCommands(commandService.pendingForFarm(farmId).stream().map(PendingCommand::from).toList());
    }

    @PostMapping("/commands/{commandId}/ack")
    @Operation(summary = "Confirm the result of an actuator order")
    public CommandState acknowledge(
            @PathVariable String commandId,
            @RequestBody(required = false) String rawBody,
            @RequestHeader(value = "X-Farm-Id", required = false) String farmIdHeader,
            @RequestHeader(value = "X-Signature", required = false) String signature) {
        Long farmId = authenticator.authenticatePost(farmIdHeader, signature, rawBody);
        JsonNode body = parse(rawBody);
        String status = requiredText(body, "status");
        if (!status.equals("EXECUTED") && !status.equals("FAILED")) {
            throw new IllegalArgumentException("status must be EXECUTED or FAILED");
        }
        Instant executedAt = optionalInstant(body, "executedAt");
        return CommandState.from(commandService.acknowledge(farmId, commandId, CommandStatus.valueOf(status),
                executedAt != null ? executedAt : Instant.now()));
    }

    @PostMapping("/forecasts")
    @Operation(summary = "Receive a pH forecast computed by the Edge")
    public ResponseEntity<Map<String, String>> forecast(
            @RequestBody(required = false) String rawBody,
            @RequestHeader(value = "X-Farm-Id", required = false) String farmIdHeader,
            @RequestHeader(value = "X-Signature", required = false) String signature) {
        Long farmId = authenticator.authenticatePost(farmIdHeader, signature, rawBody);
        JsonNode body = parse(rawBody);

        String forecastId = requiredText(body, "forecastId");
        Long pondId = required(body, "pondId").canConvertToLong() ? body.get("pondId").asLong() : null;
        Instant measuredAt = optionalInstant(body, "measuredAt");
        if (pondId == null || measuredAt == null) {
            throw new IllegalArgumentException("pondId and measuredAt are required");
        }
        PhForecast forecast = PhForecast.builder()
                .forecastId(forecastId)
                .pondId(pondId)
                .deviceId(requiredText(body, "deviceId"))
                .measuredAt(measuredAt)
                .observedPh(requiredNumber(body, "observedPh"))
                .predictedPh(requiredNumber(body, "predictedPh"))
                .targetAt(optionalInstant(body, "targetAt"))
                .limitValue(body.hasNonNull("limit") ? requiredNumber(body, "limit") : null)
                .limitType(body.hasNonNull("limitType") ? body.get("limitType").asText() : null)
                .preventive(requiredBoolean(body, "preventive"))
                .modelVersion(requiredText(body, "modelVersion"))
                .build();

        if (!externalEquipmentService.getFarmIdByPondId(pondId).map(farmId::equals).orElse(false)) {
            throw new ResourceNotFoundException("Pond not found in this farm: " + pondId);
        }
        if (forecastRepository.existsByForecastId(forecastId)) {
            return ResponseEntity.ok(Map.of("forecastId", forecastId));
        }
        forecastRepository.save(forecast);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("forecastId", forecastId));
    }

    private JsonNode parse(String rawBody) {
        try {
            JsonNode body = objectMapper.readTree(rawBody);
            if (body == null || !body.isObject()) {
                throw new IllegalArgumentException("The body must be a JSON object");
            }
            return body;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("The body is not valid JSON");
        }
    }

    private JsonNode required(JsonNode body, String field) {
        if (!body.hasNonNull(field)) {
            throw new IllegalArgumentException(field + " is required");
        }
        return body.get(field);
    }

    private String requiredText(JsonNode body, String field) {
        String value = required(body, field).asText();
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value;
    }

    private double requiredNumber(JsonNode body, String field) {
        JsonNode value = required(body, field);
        if (!value.isNumber()) {
            throw new IllegalArgumentException(field + " must be a number");
        }
        return value.asDouble();
    }

    private boolean requiredBoolean(JsonNode body, String field) {
        JsonNode value = required(body, field);
        if (!value.isBoolean()) {
            throw new IllegalArgumentException(field + " must be true or false");
        }
        return value.asBoolean();
    }

    private Instant optionalInstant(JsonNode body, String field) {
        if (!body.hasNonNull(field)) {
            return null;
        }
        try {
            return Instant.parse(body.get(field).asText());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(field + " must be an ISO-8601 UTC timestamp");
        }
    }
}
