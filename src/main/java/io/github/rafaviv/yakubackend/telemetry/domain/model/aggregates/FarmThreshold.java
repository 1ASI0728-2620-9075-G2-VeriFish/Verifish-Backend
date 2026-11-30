package io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates;

import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.Species;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;

/** Thresholds a farm configured for a species. They replace the system defaults for that farm only. */
@Entity
@Table(name = "farm_thresholds", uniqueConstraints = @UniqueConstraint(columnNames = {"farm_id", "species"}))
@Getter
public class FarmThreshold {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "farm_id", nullable = false)
    private Long farmId;

    @Enumerated(EnumType.STRING)
    @Column(name = "species", nullable = false)
    private Species species;

    @Column(nullable = false)
    private Double minTemperature;

    @Column(nullable = false)
    private Double maxTemperature;

    @Column(nullable = false)
    private Double minTurbidity;

    @Column(nullable = false)
    private Double maxTurbidity;

    private Double minPh;

    private Double maxPh;

    private Double minIca;

    protected FarmThreshold() {
    }

    public FarmThreshold(Long farmId, Species species) {
        this.farmId = farmId;
        this.species = species;
    }

    /** Copies already validated values. */
    public void apply(Threshold values) {
        this.minTemperature = values.getMinTemperature();
        this.maxTemperature = values.getMaxTemperature();
        this.minTurbidity = values.getMinTurbidity();
        this.maxTurbidity = values.getMaxTurbidity();
        this.minPh = values.getMinPh();
        this.maxPh = values.getMaxPh();
        this.minIca = values.getMinIca();
    }

    public Threshold toThreshold() {
        Threshold threshold = new Threshold(species, minTemperature, maxTemperature, minTurbidity, maxTurbidity);
        threshold.configurePh(minPh, maxPh);
        threshold.configureMinIca(minIca);
        return threshold;
    }
}
