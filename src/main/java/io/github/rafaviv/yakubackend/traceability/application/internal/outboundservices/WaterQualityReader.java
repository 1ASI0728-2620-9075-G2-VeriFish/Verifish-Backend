package io.github.rafaviv.yakubackend.traceability.application.internal.outboundservices;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.SensorReading;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.SensorType;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.SensorReadingRepository;
import io.github.rafaviv.yakubackend.traceability.domain.services.CanonicalSerializer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.DoubleSummaryStatistics;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Summarises the readings of a pond during the cycle of a batch. It only reads Telemetry data. */
@Component
public class WaterQualityReader {

    private final SensorReadingRepository readingRepository;

    public WaterQualityReader(SensorReadingRepository readingRepository) {
        this.readingRepository = readingRepository;
    }

    /** The summary that is frozen in the certificate, plus the data coverage used by the issuing policy. */
    public record Summary(Map<String, Object> content, double coveragePercent) {
    }

    public Summary summarize(Long pondId, Instant from, Instant to) {
        ZoneId zone = ZoneId.systemDefault();
        List<SensorReading> readings = readingRepository.findByPondIdAndTimestampBetween(
                pondId, LocalDateTime.ofInstant(from, zone), LocalDateTime.ofInstant(to, zone));

        Map<SensorType, DoubleSummaryStatistics> bySensor = new EnumMap<>(SensorType.class);
        Set<LocalDateTime> hoursWithData = new HashSet<>();
        for (SensorReading reading : readings) {
            if (reading.getMeasurement() == null || reading.getMeasurement().getValue() == null) {
                continue;
            }
            bySensor.computeIfAbsent(reading.getSensorType(), k -> new DoubleSummaryStatistics())
                    .accept(reading.getMeasurement().getValue());
            hoursWithData.add(reading.getTimestamp().truncatedTo(ChronoUnit.HOURS));
        }

        long cycleHours = Math.max(1, (long) Math.ceil(Duration.between(from, to).toMinutes() / 60.0));
        double coverage = Math.min(100.0, hoursWithData.size() * 100.0 / cycleHours);
        coverage = Math.round(coverage * 10.0) / 10.0;

        Map<String, Object> sensors = new TreeMap<>();
        long total = 0;
        for (Map.Entry<SensorType, DoubleSummaryStatistics> entry : bySensor.entrySet()) {
            DoubleSummaryStatistics stats = entry.getValue();
            Map<String, Object> values = new TreeMap<>();
            values.put("average", CanonicalSerializer.round2(stats.getAverage()));
            values.put("maximum", CanonicalSerializer.round2(stats.getMax()));
            values.put("minimum", CanonicalSerializer.round2(stats.getMin()));
            values.put("samples", stats.getCount());
            sensors.put(entry.getKey().name(), values);
            total += stats.getCount();
        }

        Map<String, Object> content = new TreeMap<>();
        content.put("coveragePercent", coverage);
        content.put("readings", total);
        content.put("sensors", sensors);
        return new Summary(content, coverage);
    }
}
