package io.github.rafaviv.yakubackend.notification.interfaces.rest.transform;

import io.github.rafaviv.yakubackend.notification.domain.models.commands.SendNotificationCommand;
import io.github.rafaviv.yakubackend.notification.domain.models.aggregates.Notification;
import io.github.rafaviv.yakubackend.notification.domain.models.valueobjects.NotificationType;
import io.github.rafaviv.yakubackend.notification.interfaces.rest.resources.NotificationResponseResource;
import io.github.rafaviv.yakubackend.notification.interfaces.rest.resources.SendNotificationRequestResource;

public class NotificationResourceMapper {

    public static SendNotificationCommand toCommand(SendNotificationRequestResource resource) {
        return new SendNotificationCommand(
            NotificationType.valueOf(resource.type().toUpperCase()),
            resource.message(),
            resource.userId(),
            resource.value(),
            resource.sensorType(),
            resource.hardwareStatus(),
            null
        );
    }

    public static NotificationResponseResource toResource(Notification notification) {
        var trigger = notification.getTriggerData();
        boolean hasSensor = trigger != null && trigger.sensorType() != null;
        return new NotificationResponseResource(
            notification.getId(),
            notification.getType().name(),
            notification.getMessage(),
            notification.getRecipient().userId(),
            trigger != null ? trigger.value() : null,
            hasSensor ? trigger.sensorType().name() : null,
            trigger != null ? trigger.hardwareStatus() : null,
            trigger != null ? trigger.pondId() : null,
            notification.getCreatedAt(),
            notification.getCategory().name()
        );
    }
}
