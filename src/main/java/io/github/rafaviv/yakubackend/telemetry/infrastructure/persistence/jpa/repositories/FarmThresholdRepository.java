package io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.FarmThreshold;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.Species;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FarmThresholdRepository extends JpaRepository<FarmThreshold, Long> {
    Optional<FarmThreshold> findByFarmIdAndSpecies(Long farmId, Species species);
}
