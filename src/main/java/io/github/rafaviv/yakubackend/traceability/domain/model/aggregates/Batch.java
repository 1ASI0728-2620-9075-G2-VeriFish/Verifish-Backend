package io.github.rafaviv.yakubackend.traceability.domain.model.aggregates;

import io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects.BatchStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Fish sown together in one pond. Only one batch can be active in a pond. */
@Entity
@Table(name = "trace_batches",
        indexes = @Index(name = "idx_trace_batch_pond_status", columnList = "pond_id, status"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Batch {

    /** Tolerated difference between the clock of the device and the server. */
    private static final Duration CLOCK_TOLERANCE = Duration.ofMinutes(5);
    private static final int MAX_QUANTITY = 10_000_000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "farm_id", nullable = false)
    private Long farmId;

    @Column(name = "pond_id", nullable = false)
    private Long pondId;

    @Column(name = "pond_name", nullable = false)
    private String pondName;

    @Column(nullable = false)
    private String species;

    @Column(name = "sowing_date", nullable = false)
    private Instant sowingDate;

    @Column(name = "initial_quantity", nullable = false)
    private Integer initialQuantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BatchStatus status;

    @Column(name = "harvested_at")
    private Instant harvestedAt;

    @Column(name = "biomass_kg")
    private Double biomassKg;

    @Column(name = "accumulated_mortality")
    private Integer accumulatedMortality;

    @Column(name = "harvest_temperature")
    private Double harvestTemperature;

    public static Batch sow(Long farmId, Long pondId, String pondName, String species, Instant sowingDate,
                            Integer initialQuantity, Instant now) {
        if (farmId == null || pondId == null || pondName == null || species == null) {
            throw new IllegalArgumentException("farm, pond and species are required");
        }
        if (sowingDate == null) {
            throw new IllegalArgumentException("sowingDate is required");
        }
        if (sowingDate.isAfter(now.plus(CLOCK_TOLERANCE))) {
            throw new IllegalArgumentException("sowingDate cannot be in the future");
        }
        if (initialQuantity == null || initialQuantity < 1 || initialQuantity > MAX_QUANTITY) {
            throw new IllegalArgumentException("initialQuantity must be between 1 and " + MAX_QUANTITY);
        }
        Batch batch = new Batch();
        batch.farmId = farmId;
        batch.pondId = pondId;
        batch.pondName = pondName;
        batch.species = species;
        batch.sowingDate = sowingDate.truncatedTo(ChronoUnit.SECONDS);
        batch.initialQuantity = initialQuantity;
        batch.status = BatchStatus.ACTIVE;
        return batch;
    }

    /** Closes the cycle. All the data of the harvest is required. */
    public void registerHarvest(Instant harvestedAt, Double biomassKg, Integer accumulatedMortality,
                                Double harvestTemperature, Instant now) {
        if (status != BatchStatus.ACTIVE) {
            throw new IllegalStateException("The batch was already harvested");
        }
        if (harvestedAt == null || biomassKg == null || accumulatedMortality == null || harvestTemperature == null) {
            throw new IllegalArgumentException(
                    "harvestedAt, biomassKg, accumulatedMortality and harvestTemperature are required");
        }
        if (harvestedAt.isAfter(now.plus(CLOCK_TOLERANCE))) {
            throw new IllegalArgumentException("harvestedAt cannot be in the future");
        }
        if (harvestedAt.isBefore(sowingDate)) {
            throw new IllegalArgumentException("harvestedAt cannot be before the sowing date");
        }
        if (biomassKg <= 0 || biomassKg > 10_000_000) {
            throw new IllegalArgumentException("biomassKg must be greater than 0");
        }
        if (accumulatedMortality < 0 || accumulatedMortality > initialQuantity) {
            throw new IllegalArgumentException("accumulatedMortality must be between 0 and the initial quantity");
        }
        if (harvestTemperature < 0 || harvestTemperature > 40) {
            throw new IllegalArgumentException("harvestTemperature must be between 0 and 40");
        }
        this.harvestedAt = harvestedAt.truncatedTo(ChronoUnit.SECONDS);
        this.biomassKg = biomassKg;
        this.accumulatedMortality = accumulatedMortality;
        this.harvestTemperature = harvestTemperature;
        this.status = BatchStatus.HARVESTED;
    }

    public void markCertified() {
        if (status != BatchStatus.HARVESTED) {
            throw new IllegalStateException("The batch must be harvested before it is certified");
        }
        this.status = BatchStatus.CERTIFIED;
    }
}
