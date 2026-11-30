package io.github.rafaviv.yakubackend.equipment.interfaces.rest.resources;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.MaintenanceRecord;

public final class MaintenanceResources {

    private MaintenanceResources() {
    }

    /** @param performedAt ISO-8601 UTC timestamp; now when omitted. */
    public record RecordMaintenance(String type, String notes, String performedAt) {
    }

    public record Maintenance(Long id, Long pondId, Long userId, String type, String notes, String performedAt) {
        public static Maintenance from(MaintenanceRecord record) {
            return new Maintenance(record.getId(), record.getPondId(), record.getUserId(), record.getType().name(),
                    record.getNotes(), record.getPerformedAt().toString());
        }
    }
}
