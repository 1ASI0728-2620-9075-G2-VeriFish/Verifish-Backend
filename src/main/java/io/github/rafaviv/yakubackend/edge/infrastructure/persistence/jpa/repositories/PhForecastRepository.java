package io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories;

import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.PhForecast;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

public interface PhForecastRepository extends JpaRepository<PhForecast, Long> {
    boolean existsByForecastId(String forecastId);

    boolean existsByPondIdAndPreventiveTrueAndLimitTypeAndMeasuredAtBetween(
            Long pondId, String limitType, Instant from, Instant to);

    Optional<PhForecast> findFirstByPondIdOrderByMeasuredAtDescIdDesc(Long pondId);
}
