package io.github.rafaviv.yakubackend.edge.domain.model.aggregates;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.AccessLevel;

import java.time.Instant;

/** A pH forecast computed by the Edge. */
@Entity
@Table(name = "ph_forecasts", indexes = @Index(name = "idx_ph_forecast_pond_time", columnList = "pond_id, measured_at"))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PhForecast {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String forecastId;

    @Column(name = "pond_id", nullable = false)
    private Long pondId;

    @Column(nullable = false)
    private String deviceId;

    @Column(name = "measured_at", nullable = false)
    private Instant measuredAt;

    @Column(nullable = false)
    private Double observedPh;

    @Column(nullable = false)
    private Double predictedPh;

    private Instant targetAt;

    @Column(name = "limit_value")
    private Double limitValue;

    private String limitType;

    @Column(nullable = false)
    private boolean preventive;

    @Column(nullable = false)
    private String modelVersion;
}
