package io.github.rafaviv.yakubackend.telemetry.domain.model.events;

import java.math.BigDecimal;

/**
 * Raised when a reading leaves the configured range.
 * triggerValue and triggerSensorType describe the first parameter that was out of range.
 */
public record ThresholdBreachedEvent(
        Long pondId,
        Long targetUserId,
        String severity,
        String message,
        BigDecimal triggerValue,
        String triggerSensorType
) {
}
