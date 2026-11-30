package io.github.rafaviv.yakubackend.telemetry.application.internal;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.FarmThreshold;
import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.Threshold;
import io.github.rafaviv.yakubackend.telemetry.domain.model.commands.ConfigureThresholdCommand;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.Species;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.FarmThresholdRepository;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.ThresholdRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/** Resolves and configures thresholds: the farm's own values first, the system defaults otherwise. */
@Service
public class ThresholdService {

    private final ThresholdRepository defaults;
    private final FarmThresholdRepository farmThresholds;

    public ThresholdService(ThresholdRepository defaults, FarmThresholdRepository farmThresholds) {
        this.defaults = defaults;
        this.farmThresholds = farmThresholds;
    }

    public Optional<Threshold> effective(Long farmId, Species species) {
        if (farmId != null) {
            var own = farmThresholds.findByFarmIdAndSpecies(farmId, species);
            if (own.isPresent()) {
                return own.map(FarmThreshold::toThreshold);
            }
        }
        return defaults.findBySpecies(species);
    }

    /** Saves the thresholds of one farm. Omitted values keep what currently applies to that farm. */
    @Transactional
    public Long configure(ConfigureThresholdCommand command) {
        Species species = Species.valueOf(command.species());
        Threshold current = effective(command.farmId(), species).orElse(null);

        Double minTemperature = pick(command.minTemperature(), current == null ? null : current.getMinTemperature());
        Double maxTemperature = pick(command.maxTemperature(), current == null ? null : current.getMaxTemperature());
        Double minTurbidity = pick(command.minTurbidity(), current == null ? null : current.getMinTurbidity());
        Double maxTurbidity = pick(command.maxTurbidity(), current == null ? null : current.getMaxTurbidity());
        requireRange("temperature", minTemperature, maxTemperature);
        requireRange("turbidity", minTurbidity, maxTurbidity);

        Threshold values = new Threshold(species, minTemperature, maxTemperature, minTurbidity, maxTurbidity);
        if (current != null) {
            values.configurePh(current.getMinPh(), current.getMaxPh());
            values.configureMinIca(current.getMinIca());
        }
        values.configurePh(command.minPh(), command.maxPh());
        values.configureMinIca(command.ica());

        FarmThreshold own = farmThresholds.findByFarmIdAndSpecies(command.farmId(), species)
                .orElseGet(() -> new FarmThreshold(command.farmId(), species));
        own.apply(values);
        return farmThresholds.save(own).getId();
    }

    private static Double pick(Double requested, Double current) {
        return requested != null ? requested : current;
    }

    private static void requireRange(String name, Double min, Double max) {
        if (min == null || max == null) {
            throw new IllegalArgumentException("Minimum and maximum " + name + " are required");
        }
        if (min > max) {
            throw new IllegalArgumentException("Minimum " + name + " cannot be greater than the maximum");
        }
    }
}
