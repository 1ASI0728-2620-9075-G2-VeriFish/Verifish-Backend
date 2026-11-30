package io.github.rafaviv.yakubackend.telemetry.interfaces.rest.transform;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.Threshold;
import io.github.rafaviv.yakubackend.telemetry.interfaces.rest.resources.ThresholdResource;

public class ThresholdResourceFromEntityAssembler {
    public static ThresholdResource toResourceFromEntity(Threshold entity) {
        return new ThresholdResource(
                // A farm's own thresholds have no shared id; clients expect a number.
                entity.getId() != null ? entity.getId() : Long.valueOf(0),
                entity.getSpecies() != null ? entity.getSpecies().name() : null,
                entity.getMinTemperature(),
                entity.getMaxTemperature(),
                entity.getMinTurbidity(),
                entity.getMaxTurbidity(),
                entity.getMinPh(),
                entity.getMaxPh(),
                entity.getEffectiveMinIca()
        );
    }
}
