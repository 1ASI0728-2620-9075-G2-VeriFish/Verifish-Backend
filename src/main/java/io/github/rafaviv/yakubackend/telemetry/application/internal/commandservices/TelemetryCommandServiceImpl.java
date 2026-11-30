package io.github.rafaviv.yakubackend.telemetry.application.internal.commandservices;

import io.github.rafaviv.yakubackend.telemetry.application.internal.ThresholdService;
import java.math.BigDecimal;
import io.github.rafaviv.yakubackend.telemetry.application.outboundservices.acl.ExternalEquipmentService;
import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.SensorReading;
import io.github.rafaviv.yakubackend.telemetry.domain.model.commands.ProcessGroupedTelemetryCommand;
import io.github.rafaviv.yakubackend.telemetry.domain.model.events.ThresholdBreachedEvent;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.MeasurementValue;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.SensorType;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.SensorPondMappingRepository;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.SensorReadingRepository;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.Species;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

@Service
public class TelemetryCommandServiceImpl implements TelemetryCommandService {

    private static final Logger log = LoggerFactory.getLogger(TelemetryCommandServiceImpl.class);

    private final SensorReadingRepository sensorReadingRepository;
    private final ThresholdService thresholdService;
    private final SensorPondMappingRepository sensorPondMappingRepository;
    private final ExternalEquipmentService externalEquipmentService;
    private final ApplicationEventPublisher eventPublisher;
    private final io.github.rafaviv.yakubackend.equipment.interfaces.acl.EquipmentContextFacade equipmentContextFacade;

    private static final java.time.Duration MAX_ALERT_AGE = java.time.Duration.ofMinutes(15);

    public TelemetryCommandServiceImpl(SensorReadingRepository sensorReadingRepository,
            ThresholdService thresholdService,
            SensorPondMappingRepository sensorPondMappingRepository,
            ExternalEquipmentService externalEquipmentService,
            ApplicationEventPublisher eventPublisher,
            io.github.rafaviv.yakubackend.equipment.interfaces.acl.EquipmentContextFacade equipmentContextFacade) {
        this.sensorReadingRepository = sensorReadingRepository;
        this.thresholdService = thresholdService;
        this.sensorPondMappingRepository = sensorPondMappingRepository;
        this.externalEquipmentService = externalEquipmentService;
        this.eventPublisher = eventPublisher;
        this.equipmentContextFacade = equipmentContextFacade;
    }

    @Override
    @Transactional
    public void handle(ProcessGroupedTelemetryCommand command) {
        // Resolvemos el pondId dinámicamente usando el deviceId
        Long pondId = equipmentContextFacade.getPondIdByDeviceId(command.deviceId());
        store(command, pondId, java.time.LocalDateTime.now(), true);
    }

    @Override
    @Transactional
    public void handle(ProcessGroupedTelemetryCommand command, Long pondId, java.time.LocalDateTime measuredAt) {
        // Readings replayed after an outage are kept as history but no longer raise alerts.
        boolean recent = measuredAt.isAfter(java.time.LocalDateTime.now().minus(MAX_ALERT_AGE));
        store(command, pondId, measuredAt, recent);
    }

    private void store(ProcessGroupedTelemetryCommand command, Long pondId, java.time.LocalDateTime now,
            boolean evaluateRules) {
        // We will assume the pond is valid. Saving the raw readings for non-null
        // metrics
        if (command.temperature() != null) {
            sensorReadingRepository.save(new SensorReading(pondId, SensorType.TEMPERATURE,
                    new MeasurementValue(command.temperature(), "C"), now));
        }
        if (command.turbidity() != null) {
            sensorReadingRepository.save(new SensorReading(pondId, SensorType.TURBIDITY,
                    new MeasurementValue(command.turbidity(), "NTU"), now));
        }
        if (command.ica() != null) {
            sensorReadingRepository.save(new SensorReading(pondId, SensorType.ICA,
                    new MeasurementValue(command.ica(), "INDEX"), now));
        }
        if (command.ph() != null) {
            sensorReadingRepository.save(new SensorReading(pondId, SensorType.PH,
                    new MeasurementValue(command.ph(), "pH"), now));
        }

        if (!evaluateRules) {
            return;
        }

        try {
            // Resolucion de Identidad
            String speciesName = externalEquipmentService.getSpeciesByPondId(pondId);

            // Carga de Reglas
            thresholdService.effective(
                    externalEquipmentService.getFarmIdByPondId(pondId).orElse(null), Species.valueOf(speciesName)).ifPresentOrElse(threshold -> {
                int anomaliesCount = 0;
                StringBuilder messageBuilder = new StringBuilder();
                SensorType firstSensor = null;
                Double firstValue = null;
                messageBuilder.append("Anomalies detected: ");

                // Validacion de Parametros (Lógica Condicional Segura)
                if (command.temperature() != null && threshold.isTemperatureViolation(command.temperature())) {
                    anomaliesCount++;
                    firstSensor = SensorType.TEMPERATURE;
                    firstValue = command.temperature();
                    messageBuilder.append(String.format("TEMPERATURE level is %.2f (Allowed: [%.2f, %.2f]). ",
                            command.temperature(), threshold.getMinTemperature(), threshold.getMaxTemperature()));
                }

                if (command.turbidity() != null && threshold.isTurbidityViolation(command.turbidity())) {
                    anomaliesCount++;
                    if (firstSensor == null) {
                        firstSensor = SensorType.TURBIDITY;
                        firstValue = command.turbidity();
                    }
                    messageBuilder.append(String.format("TURBIDITY level is %.2f (Allowed: [%.2f, %.2f]). ",
                            command.turbidity(), threshold.getMinTurbidity(), threshold.getMaxTurbidity()));
                }
                if (command.ph() != null && threshold.isPhViolation(command.ph())) {
                    anomaliesCount++;
                    if (firstSensor == null) {
                        firstSensor = SensorType.PH;
                        firstValue = command.ph();
                    }
                    messageBuilder.append(String.format("PH level is %.2f (Allowed: [%.2f, %.2f]). ",
                            command.ph(), threshold.getMinPh(), threshold.getMaxPh()));
                }

                // Evaluacion de Escalamiento
                if (anomaliesCount == 0) {
                    return; // Silent finish
                }

                BigDecimal triggerValue = BigDecimal.valueOf(firstValue);
                String triggerSensor = firstSensor.name();

                String severity;
                if (anomaliesCount == 1) {
                    severity = "WARNING";
                    Long targetUserId = externalEquipmentService.getOperatorIdByPondId(pondId);
                    messageBuilder.append(String.format("For species %s in pond %d.", speciesName, pondId));
                    ThresholdBreachedEvent event = new ThresholdBreachedEvent(
                            pondId,
                            targetUserId,
                            severity,
                            "[" + severity + "] " + messageBuilder.toString(),
                            triggerValue,
                            triggerSensor);
                    eventPublisher.publishEvent(event);
                } else {
                    severity = "CRITICAL";
                    Long adminId = externalEquipmentService.getUserIdByPondId(pondId);
                    Long operatorId = externalEquipmentService.getOperatorIdByPondId(pondId);
                    messageBuilder.append(String.format("For species %s in pond %d.", speciesName, pondId));
                    String finalMessage = "[" + severity + "] " + messageBuilder.toString();

                    // Alerta al Admin
                    eventPublisher.publishEvent(new ThresholdBreachedEvent(
                            pondId, adminId, severity, finalMessage, triggerValue, triggerSensor));

                    // Alerta al Operador (si es distinto al Admin)
                    if (!adminId.equals(operatorId)) {
                        eventPublisher
                                .publishEvent(new ThresholdBreachedEvent(
                                pondId, operatorId, severity, finalMessage, triggerValue, triggerSensor));
                    }
                }
            }, () -> {
                log.warn("No thresholds configured for species: {}", speciesName);
            });

        } catch (Exception e) {
            log.warn("Failed to evaluate telemetry rules for pond {}: {}", pondId, e.getMessage());
        }
    }

    @Override
    @Transactional
    public Long handle(
            io.github.rafaviv.yakubackend.telemetry.domain.model.commands.ConfigureThresholdCommand command) {
        // The farm Edge downloads the new values with its next configuration request.
        return thresholdService.configure(command);
    }
}
