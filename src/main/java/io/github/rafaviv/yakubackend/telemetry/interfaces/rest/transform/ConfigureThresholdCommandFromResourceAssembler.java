package io.github.rafaviv.yakubackend.telemetry.interfaces.rest.transform;

import io.github.rafaviv.yakubackend.telemetry.domain.model.commands.ConfigureThresholdCommand;
import io.github.rafaviv.yakubackend.telemetry.interfaces.rest.resources.ConfigureThresholdResource;

public class ConfigureThresholdCommandFromResourceAssembler {
    public static ConfigureThresholdCommand toCommandFromResource(ConfigureThresholdResource resource, Long farmId) {
        return new ConfigureThresholdCommand(
                farmId,
                resource.species(),
                resource.minTemperature(),
                resource.maxTemperature(),
                resource.minTurbidity(),
                resource.maxTurbidity(),
                resource.minPh(),
                resource.maxPh(),
                resource.ica()
        );
    }
}
