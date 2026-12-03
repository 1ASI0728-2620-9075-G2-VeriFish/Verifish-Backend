package io.github.rafaviv.yakubackend.notification.domain.models.valueobjects;

import java.math.BigDecimal;

public record TriggerSnapshot(
    BigDecimal value,
    SensorType sensorType,
    String hardwareStatus,
    Long pondId
) {
    public TriggerSnapshot(BigDecimal value, SensorType sensorType, String hardwareStatus) {
        this(value, sensorType, hardwareStatus, null);
    }
}
