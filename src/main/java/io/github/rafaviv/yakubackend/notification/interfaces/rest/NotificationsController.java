package io.github.rafaviv.yakubackend.notification.interfaces.rest;

import io.github.rafaviv.yakubackend.iam.infrastructure.authorization.sfs.model.UserDetailsImpl;
import io.github.rafaviv.yakubackend.shared.security.FarmAccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import io.github.rafaviv.yakubackend.notification.domain.models.queries.ListNotificationsQuery;
import io.github.rafaviv.yakubackend.notification.application.internal.queryservices.ListNotificationsQueryService;
import io.github.rafaviv.yakubackend.notification.infrastructure.persistance.jpa.NotificationJpaRepository;
import io.github.rafaviv.yakubackend.notification.interfaces.rest.resources.NotificationResponseResource;
import io.github.rafaviv.yakubackend.notification.interfaces.rest.transform.NotificationResourceMapper;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/users/{userId}/notifications")
public class NotificationsController {

    private final ListNotificationsQueryService listNotificationsQueryHandler;
    private final NotificationJpaRepository notificationJpaRepository;

    public NotificationsController(ListNotificationsQueryService listNotificationsQueryHandler,
                                   NotificationJpaRepository notificationJpaRepository) {
        this.listNotificationsQueryHandler = listNotificationsQueryHandler;
        this.notificationJpaRepository = notificationJpaRepository;
    }

    @GetMapping
    public ResponseEntity<List<NotificationResponseResource>> getNotificationsByUserId(
            @PathVariable Long userId, Authentication authentication) {
        requireOwner(userId, authentication);
        var query = new ListNotificationsQuery(userId);
        var notifications = listNotificationsQueryHandler.handle(query);

        var responseResources = notifications.stream()
                .map(NotificationResourceMapper::toResource)
                .collect(Collectors.toList());

        return ResponseEntity.ok(responseResources);
    }

    @PatchMapping("/read")
    public ResponseEntity<Void> markAllAsRead(@PathVariable Long userId, Authentication authentication) {
        requireOwner(userId, authentication);
        notificationJpaRepository.markAllAsReadByUserId(userId);
        return ResponseEntity.ok().build();
    }

    /** Notifications are private: only their recipient may read or update them. */
    private void requireOwner(Long userId, Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof UserDetailsImpl user)
                || !user.getId().equals(userId)) {
            throw new FarmAccessDeniedException();
        }
    }
}
