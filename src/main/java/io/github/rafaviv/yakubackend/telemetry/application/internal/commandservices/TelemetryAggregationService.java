package io.github.rafaviv.yakubackend.telemetry.application.internal.commandservices;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.MeasurementAggregate;
import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.SensorReading;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.SensorType;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.MeasurementAggregateRepository;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.SensorReadingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.DoubleSummaryStatistics;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Summarises raw sensor readings into one row per pond, sensor and hour.
 * Running it again over the same period updates the existing rows.
 */
@Service
public class TelemetryAggregationService {

    private final SensorReadingRepository sensorReadingRepository;
    private final MeasurementAggregateRepository measurementAggregateRepository;

    public TelemetryAggregationService(SensorReadingRepository sensorReadingRepository,
                                       MeasurementAggregateRepository measurementAggregateRepository) {
        this.sensorReadingRepository = sensorReadingRepository;
        this.measurementAggregateRepository = measurementAggregateRepository;
    }

    private record Bucket(Long pondId, SensorType sensorType, LocalDateTime hour) {
    }

    /**
     * @param from inclusive lower bound, rounded down to the hour so that no hour is summarised partially
     * @param to   exclusive upper bound
     * @return number of hourly rows created or updated
     */
    @Transactional
    public int aggregate(LocalDateTime from, LocalDateTime to) {
        LocalDateTime start = from.truncatedTo(ChronoUnit.HOURS);
        Map<Bucket, DoubleSummaryStatistics> buckets = sensorReadingRepository
                .findByTimestampGreaterThanEqualAndTimestampLessThan(start, to)
                .stream()
                .filter(reading -> reading.getMeasurement() != null)
                .collect(Collectors.groupingBy(
                        (SensorReading reading) -> new Bucket(reading.getPondId(), reading.getSensorType(),
                                reading.getTimestamp().truncatedTo(ChronoUnit.HOURS)),
                        Collectors.summarizingDouble((SensorReading reading) -> reading.getMeasurement().getValue())));

        buckets.forEach(this::upsert);
        return buckets.size();
    }

    private void upsert(Bucket bucket, DoubleSummaryStatistics stats) {
        int count = Math.toIntExact(stats.getCount());
        MeasurementAggregate aggregate = measurementAggregateRepository
                .findFirstByPondIdAndSensorTypeAndPeriodStart(bucket.pondId(), bucket.sensorType(), bucket.hour())
                .map(existing -> {
                    existing.recalculate(stats.getMin(), stats.getMax(), stats.getAverage(), count);
                    return existing;
                })
                .orElseGet(() -> new MeasurementAggregate(bucket.pondId(), bucket.sensorType(),
                        stats.getMin(), stats.getMax(), stats.getAverage(), count,
                        bucket.hour(), bucket.hour().plusHours(1)));
        measurementAggregateRepository.save(aggregate);
    }
}
