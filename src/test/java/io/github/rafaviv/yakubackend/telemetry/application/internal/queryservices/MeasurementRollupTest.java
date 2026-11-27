package io.github.rafaviv.yakubackend.telemetry.application.internal.queryservices;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.MeasurementAggregate;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.SensorType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MeasurementRollupTest {

    private MeasurementAggregate hourly(LocalDateTime start, double average, int samples) {
        return new MeasurementAggregate(1L, SensorType.PH, average - 1, average + 1, average, samples,
                start, start.plusHours(1));
    }

    @Test
    @DisplayName("Hourly rows are combined by day, weighted by their sample count and ordered by date")
    void combinesByDay() {
        LocalDateTime day = LocalDateTime.of(2026, 1, 10, 0, 0);

        List<MeasurementAggregate> result = MeasurementRollup.combine(
                List.of(hourly(day.plusDays(1), 7.0, 1), hourly(day.plusHours(8), 6.0, 1), hourly(day.plusHours(9), 8.0, 3)),
                time -> time.truncatedTo(ChronoUnit.DAYS),
                time -> time.plusDays(1));

        assertEquals(2, result.size());
        assertEquals(day, result.get(0).getPeriodStart());
        assertEquals(7.5, result.get(0).getAverageValue());
        assertEquals(5.0, result.get(0).getMinValue());
        assertEquals(9.0, result.get(0).getMaxValue());
        assertEquals(4, result.get(0).getSampleCount());
    }
}
