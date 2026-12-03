package io.github.rafaviv.yakubackend.notification.interfaces.rest;

import io.github.rafaviv.yakubackend.shared.security.FarmAuthenticationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import io.github.rafaviv.yakubackend.notification.application.internal.commandservices.SendNotificationCommandService;
import io.github.rafaviv.yakubackend.notification.interfaces.rest.resources.SendNotificationRequestResource;
import io.github.rafaviv.yakubackend.notification.interfaces.rest.transform.NotificationResourceMapper;

@RestController
@RequestMapping("/api/v1/webhooks/notifications")
public class NotificationWebhookController {

    private final SendNotificationCommandService sendNotificationCommandHandler;
    /** Shared secret for external senders. Empty = open (local/dev); set it in production. */
    @Value("${notification.webhook.secret:}")
    private String webhookSecret;

    public NotificationWebhookController(SendNotificationCommandService sendNotificationCommandHandler) {
        this.sendNotificationCommandHandler = sendNotificationCommandHandler;
    }

    @PostMapping
    public ResponseEntity<Void> receiveAlert(
            @RequestHeader(value = "X-Webhook-Secret", required = false) String secret,
            @RequestBody SendNotificationRequestResource resource) {
        if (!webhookSecret.isBlank() && !webhookSecret.equals(secret)) {
            throw new FarmAuthenticationException();
        }
        var command = NotificationResourceMapper.toCommand(resource);
        sendNotificationCommandHandler.handle(command);
        return new ResponseEntity<>(HttpStatus.CREATED);
    }
}
