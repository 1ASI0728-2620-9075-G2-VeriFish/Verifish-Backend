package io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.MeasurementAggregate;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.SensorType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface MeasurementAggregateRepository extends JpaRepository<MeasurementAggregate, Long> {
    
    Optional<MeasurementAggregate> findFirstByPondIdAndSensorTypeAndPeriodStart(Long pondId, SensorType sensorType, LocalDateTime periodStart);
    List<MeasurementAggregate> findByPondIdAndPeriodStartGreaterThanEqual(Long pondId, LocalDateTime start);
    
    List<MeasurementAggregate> findByPondIdAndSensorTypeAndPeriodStartGreaterThanEqual(Long pondId, SensorType sensorType, LocalDateTime start);
}
