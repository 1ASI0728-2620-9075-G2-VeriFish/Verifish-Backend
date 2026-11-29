package io.github.rafaviv.yakubackend.telemetry.interfaces.rest.resources;

public record ThresholdResource(
        Long id,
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
