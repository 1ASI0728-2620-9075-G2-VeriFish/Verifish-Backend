package io.github.rafaviv.yakubackend.notification.application.internal.eventhandlers;

import io.github.rafaviv.yakubackend.edge.domain.model.events.PreventivePhRiskDetectedEvent;
import io.github.rafaviv.yakubackend.notification.application.internal.commandservices.SendNotificationCommandService;
import io.github.rafaviv.yakubackend.notification.domain.models.commands.SendNotificationCommand;
import io.github.rafaviv.yakubackend.notification.domain.models.valueobjects.NotificationCategory;
import io.github.rafaviv.yakubackend.notification.domain.models.valueobjects.NotificationType;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Puts a preventive pH warning in the inbox (and push) of each person in charge of the pond. */
@Component
public class PreventivePhRiskEventHandler {

    private final SendNotificationCommandService commandService;

    public PreventivePhRiskEventHandler(SendNotificationCommandService commandService) {
        this.commandService = commandService;
    }

    @EventListener
    public void on(PreventivePhRiskDetectedEvent event) {
        for (Long userId : event.recipientUserIds()) {
            commandService.handle(new SendNotificationCommand(
                    NotificationType.WARNING,
                    event.message(),
                    userId,
                    BigDecimal.valueOf(event.observedPh()),
                    "PH",
                    null,
                    event.pondId(),
                    NotificationCategory.PREVENTIVE_PH));
        }
    }
}
