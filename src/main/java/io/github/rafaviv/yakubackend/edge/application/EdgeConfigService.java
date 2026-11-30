package io.github.rafaviv.yakubackend.edge.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.rafaviv.yakubackend.edge.interfaces.rest.resources.EdgeConfigResource;
import io.github.rafaviv.yakubackend.edge.interfaces.rest.resources.EdgeConfigResource.PondConfig;
import io.github.rafaviv.yakubackend.edge.interfaces.rest.resources.EdgeConfigResource.Thresholds;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Pond;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.DeviceCodes;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.EquipmentRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.PondRepository;
import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.Threshold;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.Species;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.ThresholdRepository;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** Builds the configuration the Edge downloads: ponds with devices and their thresholds. */
@Service
public class EdgeConfigService {

    /** Used when a species has no configured thresholds. */
    private static final Thresholds DEFAULTS = new Thresholds(6.5, 8.0, 10.0, 18.0, 0.0, 25.0, 40.0);

    private final PondRepository pondRepository;
    private final EquipmentRepository equipmentRepository;
    private final ThresholdRepository thresholdRepository;
    private final ObjectMapper objectMapper;

    public EdgeConfigService(PondRepository pondRepository, EquipmentRepository equipmentRepository,
                             ThresholdRepository thresholdRepository, ObjectMapper objectMapper) {
        this.pondRepository = pondRepository;
        this.equipmentRepository = equipmentRepository;
        this.thresholdRepository = thresholdRepository;
        this.objectMapper = objectMapper;
    }

    public EdgeConfigResource forFarm(Long farmId) {
        List<Equipment> equipment = equipmentRepository.findByFarmId(farmId);
        List<PondConfig> ponds = pondRepository.findByFarmId(farmId).stream()
                .sorted(Comparator.comparing(Pond::getId))
                .map(pond -> new PondConfig(
                        pond.getId(),
                        pond.getSpecies().name(),
                        deviceIdsOf(pond.getId(), equipment),
                        thresholdsOf(pond.getSpecies().name()),
                        null))
                .filter(pond -> !pond.deviceIds().isEmpty())
                .toList();
        return new EdgeConfigResource(farmId, versionOf(ponds), ponds);
    }

    private List<String> deviceIdsOf(Long pondId, List<Equipment> equipment) {
        return equipment.stream()
                .filter(e -> pondId.equals(e.getPondId()))
                .map(Equipment::getPhysicalCode)
                .filter(Objects::nonNull)
                .map(DeviceCodes::deviceIdOf)
                .distinct()
                .sorted()
                .toList();
    }

    private Thresholds thresholdsOf(String speciesName) {
        Species species;
        try {
            species = Species.valueOf(speciesName);
        } catch (IllegalArgumentException e) {
            return DEFAULTS;
        }
        return thresholdRepository.findBySpecies(species).map(this::toResource).orElse(DEFAULTS);
    }

    private Thresholds toResource(Threshold t) {
        return new Thresholds(
                t.getMinPh() != null ? t.getMinPh() : DEFAULTS.minPh(),
                t.getMaxPh() != null ? t.getMaxPh() : DEFAULTS.maxPh(),
                t.getMinTemperature(),
                t.getMaxTemperature(),
                t.getMinTurbidity(),
                t.getMaxTurbidity(),
                t.getEffectiveMinIca());
    }

    /** Changes only when the content changes. */
    private String versionOf(List<PondConfig> ponds) {
        try {
            var digest = MessageDigest.getInstance("SHA-256")
                    .digest(objectMapper.writeValueAsString(ponds).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 6);
        } catch (NoSuchAlgorithmException | JsonProcessingException e) {
            throw new IllegalStateException("Unable to compute the configuration version", e);
        }
    }
}
