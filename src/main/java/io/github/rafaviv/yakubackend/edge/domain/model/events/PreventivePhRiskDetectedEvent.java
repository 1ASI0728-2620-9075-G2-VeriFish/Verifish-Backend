package io.github.rafaviv.yakubackend.edge.domain.model.events;

import java.util.List;

/** A new pH risk was forecast for a pond; published once while the risk lasts. */
public record PreventivePhRiskDetectedEvent(
        Long pondId,
        List<Long> recipientUserIds,
        String message,
        double observedPh) {
}
