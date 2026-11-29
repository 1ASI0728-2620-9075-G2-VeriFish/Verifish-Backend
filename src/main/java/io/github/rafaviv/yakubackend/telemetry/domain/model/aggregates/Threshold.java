package io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates;

import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.Species;
import jakarta.persistence.*;
import lombok.Getter;
import org.springframework.data.domain.AbstractAggregateRoot;

@Entity
@Table(name = "thresholds")
@Getter
public class Threshold extends AbstractAggregateRoot<Threshold> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true)
    private Species species;

    @Column(nullable = false)
    private Double minTemperature;

    @Column(nullable = false)
    private Double maxTemperature;



    @Column(nullable = false)
    private Double minTurbidity;

    @Column(nullable = false)
    private Double maxTurbidity;

    /** Nullable so that rows created before pH monitoring remain valid. */
    @Column
    private Double minPh;

    @Column
    private Double maxPh;

    /** Minimum acceptable water quality index (0-100). The index itself is computed by the Edge. */
    @Column
    private Double minIca;

    public static final double DEFAULT_MIN_ICA = 40.0;

    protected Threshold() {
    }

    public Threshold(Species species, Double minTemperature, Double maxTemperature, Double minTurbidity, Double maxTurbidity) {
        this.species = species;
        this.minTemperature = minTemperature;
        this.maxTemperature = maxTemperature;
        this.minTurbidity = minTurbidity;
        this.maxTurbidity = maxTurbidity;
    }

    public void update(Double minTemperature, Double maxTemperature, Double minTurbidity, Double maxTurbidity) {
        this.minTemperature = minTemperature;
        this.maxTemperature = maxTemperature;
        this.minTurbidity = minTurbidity;
        this.maxTurbidity = maxTurbidity;
    }

    /** Updates the pH range. A null bound keeps the current value. */
    public void configurePh(Double minPh, Double maxPh) {
        Double newMin = minPh != null ? minPh : this.minPh;
        Double newMax = maxPh != null ? maxPh : this.maxPh;
        if (newMin != null && newMax != null && newMin > newMax) {
            throw new IllegalArgumentException("Minimum pH cannot be greater than maximum pH");
        }
        this.minPh = newMin;
        this.maxPh = newMax;
    }

    /** Updates the minimum acceptable water quality index. A null value keeps the current one. */
    public void configureMinIca(Double minIca) {
        if (minIca == null) {
            return;
        }
        if (minIca < 0 || minIca > 100) {
            throw new IllegalArgumentException("Minimum ICA must be between 0 and 100");
        }
        this.minIca = minIca;
    }

    public Double getEffectiveMinIca() {
        return minIca != null ? minIca : DEFAULT_MIN_ICA;
    }

    public boolean isPhViolation(Double ph) {
        return (minPh != null && ph < minPh) || (maxPh != null && ph > maxPh);
    }

    public boolean isTemperatureViolation(Double temperature) {
        return temperature < minTemperature || temperature > maxTemperature;
    }

    public boolean isTurbidityViolation(Double turbidity) {
        return turbidity < minTurbidity || turbidity > maxTurbidity;
    }
}
