package io.github.rafaviv.yakubackend.notification.application.internal.eventhandlers;

import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.MaintenanceRepository;
import io.github.rafaviv.yakubackend.notification.application.internal.commandservices.SendNotificationCommandService;
import io.github.rafaviv.yakubackend.notification.domain.models.commands.SendNotificationCommand;
import io.github.rafaviv.yakubackend.notification.domain.models.valueobjects.NotificationCategory;
import io.github.rafaviv.yakubackend.notification.domain.models.valueobjects.NotificationType;
import io.github.rafaviv.yakubackend.notification.domain.models.valueobjects.SensorType;
import io.github.rafaviv.yakubackend.notification.infrastructure.persistance.jpa.NotificationJpaRepository;
import io.github.rafaviv.yakubackend.telemetry.domain.model.events.ThresholdBreachedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Component
public class ThresholdBreachedEventHandler {

    private static final Logger log = LoggerFactory.getLogger(ThresholdBreachedEventHandler.class);
    private final SendNotificationCommandService commandService;

    private final NotificationJpaRepository notificationRepository;
    private final MaintenanceRepository maintenanceRepository;
    private final Duration repeatAfter;

    public ThresholdBreachedEventHandler(SendNotificationCommandService commandService,
                                         NotificationJpaRepository notificationRepository,
                                         MaintenanceRepository maintenanceRepository,
                                         @Value("${alerts.repeat-minutes:10}") long repeatMinutes) {
        this.commandService = commandService;
        this.notificationRepository = notificationRepository;
        this.maintenanceRepository = maintenanceRepository;
        this.repeatAfter = Duration.ofMinutes(repeatMinutes);
    }

    @EventListener
    public void on(ThresholdBreachedEvent event) {
        log.info("Received ThresholdBreachedEvent for pond {} targetUser {}", event.pondId(), event.targetUserId());

        NotificationType type;
        try {
            type = NotificationType.valueOf(event.severity().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            log.warn("Invalid or missing severity in ThresholdBreachedEvent, defaulting to WARNING. Value: {}", event.severity());
            type = NotificationType.WARNING;
        }

        if (alreadyWarned(event, type)) {
            log.debug("Alert of pond {} already sent to user {}", event.pondId(), event.targetUserId());
            return;
        }

        SendNotificationCommand command = new SendNotificationCommand(
                type,
                event.message(),
                event.targetUserId(),
                event.triggerValue(),
                event.triggerSensorType(),
                null,
                event.pondId()
        );

        commandService.handle(command);
    }

    /**
     * Readings arrive every few seconds, so the same alert (person, pond, sensor and severity) is repeated
     * only after a while. A maintenance closes it, and a new violation is announced again.
     */
    private boolean alreadyWarned(ThresholdBreachedEvent event, NotificationType type) {
        LocalDateTime since = LocalDateTime.now().minus(repeatAfter);
        LocalDateTime lastCare = maintenanceRepository
                .findFirstByPondIdOrderByPerformedAtDescIdDesc(event.pondId())
                .map(record -> LocalDateTime.ofInstant(record.getPerformedAt(), ZoneId.systemDefault()))
                .orElse(null);
        if (lastCare != null && lastCare.isAfter(since)) {
            since = lastCare;
        }
        SensorType sensor = event.triggerSensorType() != null ? SensorType.valueOf(event.triggerSensorType()) : null;
        return notificationRepository
                .existsByRecipientUserIdAndPondIdAndTriggerSensorTypeAndTypeAndCategoryAndCreatedAtAfter(
                        event.targetUserId(), event.pondId(), sensor, type,
                        NotificationCategory.THRESHOLD.name(), since);
    }
}
