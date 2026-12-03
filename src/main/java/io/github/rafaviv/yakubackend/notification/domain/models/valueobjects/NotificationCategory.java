package io.github.rafaviv.yakubackend.notification.domain.models.valueobjects;

public enum NotificationCategory {
    /** A real measurement is outside its limits. */
    THRESHOLD,
    /** A forecast expects the pH to cross a limit. */
    PREVENTIVE_PH
}
