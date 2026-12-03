package io.github.rafaviv.yakubackend.telemetry.application.internal.queryservices;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.MeasurementAggregate;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.SensorType;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/** Combines aggregates into longer periods. The results are read-only views and are not persisted. */
final class MeasurementRollup {

    private MeasurementRollup() {
    }

    private record Bucket(SensorType sensorType, LocalDateTime start) {
    }

    static List<MeasurementAggregate> combine(List<MeasurementAggregate> source,
                                              UnaryOperator<LocalDateTime> periodStart,
                                              UnaryOperator<LocalDateTime> periodEnd) {
        Map<Bucket, List<MeasurementAggregate>> buckets = source.stream()
                .collect(Collectors.groupingBy(item ->
                        new Bucket(item.getSensorType(), periodStart.apply(item.getPeriodStart()))));

        return buckets.entrySet().stream()
                .map(entry -> merge(entry.getKey(), entry.getValue(), periodEnd.apply(entry.getKey().start())))
                .sorted(Comparator.comparing(MeasurementAggregate::getPeriodStart)
                        .thenComparing(MeasurementAggregate::getSensorType))
                .toList();
    }

    private static MeasurementAggregate merge(Bucket bucket, List<MeasurementAggregate> items, LocalDateTime end) {
        Double min = items.stream().map(MeasurementAggregate::getMinValue).filter(Objects::nonNull)
                .min(Double::compare).orElse(null);
        Double max = items.stream().map(MeasurementAggregate::getMaxValue).filter(Objects::nonNull)
                .max(Double::compare).orElse(null);

        double weightedSum = 0;
        int samples = 0;
        for (MeasurementAggregate item : items) {
            if (item.getAverageValue() == null) {
                continue;
            }
            int weight = item.getSampleCount() != null ? item.getSampleCount() : 1;
            weightedSum += item.getAverageValue() * weight;
            samples += weight;
        }
        Double average = samples > 0 ? weightedSum / samples : null;

        return new MeasurementAggregate(items.get(0).getPondId(), bucket.sensorType(), min, max, average,
                samples, bucket.start(), end);
    }
}
