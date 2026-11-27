package io.github.rafaviv.yakubackend.telemetry.application.internal.commandservices;

import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.MeasurementAggregate;
import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.SensorReading;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.MeasurementValue;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.SensorType;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.MeasurementAggregateRepository;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.SensorReadingRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TelemetryAggregationServiceTest {

    private final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    private final MeasurementAggregateRepository aggregates = mock(MeasurementAggregateRepository.class);
    private final TelemetryAggregationService service = new TelemetryAggregationService(readings, aggregates);

    private final LocalDateTime hour = LocalDateTime.of(2026, 1, 10, 9, 0);

    private SensorReading temperature(double value, int minute) {
        return new SensorReading(1L, SensorType.TEMPERATURE, new MeasurementValue(value, "C"), hour.plusMinutes(minute));
    }

    @Test
    @DisplayName("Readings of the same hour are summarised into one row")
    void summarisesOneHour() {
        when(readings.findByTimestampGreaterThanEqualAndTimestampLessThan(hour, hour.plusHours(1)))
                .thenReturn(List.of(temperature(10.0, 5), temperature(14.0, 20), temperature(18.0, 50)));
        when(aggregates.findFirstByPondIdAndSensorTypeAndPeriodStart(1L, SensorType.TEMPERATURE, hour))
                .thenReturn(Optional.empty());

        int rows = service.aggregate(hour.plusMinutes(30), hour.plusHours(1));

        ArgumentCaptor<MeasurementAggregate> captor = ArgumentCaptor.forClass(MeasurementAggregate.class);
        verify(aggregates).save(captor.capture());
        assertEquals(1, rows);
        assertEquals(10.0, captor.getValue().getMinValue());
        assertEquals(18.0, captor.getValue().getMaxValue());
        assertEquals(14.0, captor.getValue().getAverageValue());
        assertEquals(3, captor.getValue().getSampleCount());
        assertEquals(hour, captor.getValue().getPeriodStart());
    }

    @Test
    @DisplayName("Running the aggregation again updates the existing row")
    void updatesExistingRow() {
        var existing = new MeasurementAggregate(1L, SensorType.TEMPERATURE, 10.0, 10.0, 10.0, 1, hour, hour.plusHours(1));
        when(readings.findByTimestampGreaterThanEqualAndTimestampLessThan(any(), any()))
                .thenReturn(List.of(temperature(10.0, 5), temperature(12.0, 10)));
        when(aggregates.findFirstByPondIdAndSensorTypeAndPeriodStart(1L, SensorType.TEMPERATURE, hour))
                .thenReturn(Optional.of(existing));

        service.aggregate(hour, hour.plusHours(1));

        verify(aggregates).save(existing);
        assertEquals(11.0, existing.getAverageValue());
        assertEquals(2, existing.getSampleCount());
    }
}
