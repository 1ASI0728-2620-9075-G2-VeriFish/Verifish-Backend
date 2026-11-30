package io.github.rafaviv.yakubackend.edge.interfaces.rest.resources;

import java.util.List;

public record EdgeConfigResource(Long farmId, String configVersion, List<PondConfig> ponds) {

    public record PondConfig(Long pondId, String species, List<String> deviceIds, Thresholds thresholds,
                             String lastCareAt) {
    }

    public record Thresholds(Double minPh, Double maxPh, Double minTemperature, Double maxTemperature,
                             Double minTurbidity, Double maxTurbidity, Double minIca) {
    }
}
