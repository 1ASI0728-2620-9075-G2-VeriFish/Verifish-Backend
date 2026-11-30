package io.github.rafaviv.yakubackend.telemetry.infrastructure.configuration.infrastructure.persistence.jpa.seeding;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.Threshold;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.Species;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.ThresholdRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(2)
public class ThresholdSeeder implements CommandLineRunner {
    private final ThresholdRepository thresholdRepository;

    public ThresholdSeeder(ThresholdRepository thresholdRepository) {
        this.thresholdRepository = thresholdRepository;
    }

    /** pH range for rainbow trout used by the Edge configuration; shared default for all species. */
    private static final double DEFAULT_MIN_PH = 6.5;
    private static final double DEFAULT_MAX_PH = 8.0;

    @Override
    public void run(String... args) {
        seed(Species.TRUCHA, 10.0, 18.0, 0.0, 25.0);
        correctFormerTroutTurbidity();
        seed(Species.PAICHE, 25.0, 32.0, 2.5, 3.8);
        seed(Species.TILAPIA, 20.0, 30.0, 3.0, 4.0);
    }

    /** Replaces the former trout turbidity range (3.5-4.5 NTU), which flagged normal water. */
    private void correctFormerTroutTurbidity() {
        thresholdRepository.findBySpecies(Species.TRUCHA)
                .filter(t -> t.getMinTurbidity() == 3.5 && t.getMaxTurbidity() == 4.5)
                .ifPresent(t -> {
                    t.update(t.getMinTemperature(), t.getMaxTemperature(), 0.0, 25.0);
                    thresholdRepository.save(t);
                });
    }

    private void seed(Species species, double minTemp, double maxTemp, double minTurb, double maxTurb) {
        var existing = thresholdRepository.findBySpecies(species);
        if (existing.isEmpty()) {
            Threshold threshold = new Threshold(species, minTemp, maxTemp, minTurb, maxTurb);
            threshold.configurePh(DEFAULT_MIN_PH, DEFAULT_MAX_PH);
            thresholdRepository.save(threshold);
            System.out.println("Seeded " + species + " thresholds.");
            return;
        }
        // Rows created before pH monitoring get the default range; configured values are preserved.
        Threshold threshold = existing.get();
        if (threshold.getMinPh() == null && threshold.getMaxPh() == null) {
            threshold.configurePh(DEFAULT_MIN_PH, DEFAULT_MAX_PH);
            thresholdRepository.save(threshold);
        }
    }
}
