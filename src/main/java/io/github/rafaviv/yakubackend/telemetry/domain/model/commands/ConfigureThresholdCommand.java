package io.github.rafaviv.yakubackend.telemetry.domain.model.commands;

public record ConfigureThresholdCommand(
        Long farmId,
        String species,
        Double minTemperature,
        Double maxTemperature,
        Double minTurbidity,
        Double maxTurbidity,
        Double minPh,
        Double maxPh,
        Double ica
) {
}
