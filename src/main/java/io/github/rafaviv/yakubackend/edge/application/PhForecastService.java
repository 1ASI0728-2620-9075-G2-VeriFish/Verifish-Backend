package io.github.rafaviv.yakubackend.edge.application;

import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.PhForecast;
import io.github.rafaviv.yakubackend.edge.domain.model.events.PreventivePhRiskDetectedEvent;
import io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories.PhForecastRepository;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Farm;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.MaintenanceRecord;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Pond;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.FarmRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.MaintenanceRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.PondRepository;
import io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/** Stores the forecasts of the Edge and warns once about each new pH risk. */
@Service
public class PhForecastService {

    private static final Logger log = LoggerFactory.getLogger(PhForecastService.class);
    /** Older forecasts are history, not something to act on. */
    private static final Duration STALE_AFTER = Duration.ofMinutes(15);

    private final PhForecastRepository forecastRepository;
    private final PondRepository pondRepository;
    private final FarmRepository farmRepository;
    private final MaintenanceRepository maintenanceRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Duration quietPeriod;

    public PhForecastService(PhForecastRepository forecastRepository, PondRepository pondRepository,
                             FarmRepository farmRepository, MaintenanceRepository maintenanceRepository,
                             ApplicationEventPublisher eventPublisher,
                             @Value("${edge.preventive-quiet-seconds:180}") long quietSeconds) {
        this.forecastRepository = forecastRepository;
        this.pondRepository = pondRepository;
        this.farmRepository = farmRepository;
        this.maintenanceRepository = maintenanceRepository;
        this.eventPublisher = eventPublisher;
        this.quietPeriod = Duration.ofSeconds(quietSeconds);
    }

    /** @return false when the forecast had already been received. */
    public boolean receive(Long farmId, PhForecast forecast) {
        Pond pond = pondRepository.findById(forecast.getPondId())
                .filter(p -> farmId.equals(p.getFarmId()))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Pond not found in this farm: " + forecast.getPondId()));
        if (forecastRepository.existsByForecastId(forecast.getForecastId())) {
            return false;
        }
        boolean newRisk = startsRisk(forecast);
        forecastRepository.save(forecast);
        if (newRisk) {
            warn(pond, forecast);
        }
        return true;
    }

    /**
     * A risk starts when no forecast warned about the same limit during the quiet period.
     * A maintenance closes the previous risk.
     */
    private boolean startsRisk(PhForecast forecast) {
        if (!forecast.isPreventive() || forecast.getMeasuredAt().isBefore(Instant.now().minus(STALE_AFTER))) {
            return false;
        }
        Instant since = forecast.getMeasuredAt().minus(quietPeriod);
        Instant lastCare = maintenanceRepository
                .findFirstByPondIdOrderByPerformedAtDescIdDesc(forecast.getPondId())
                .map(MaintenanceRecord::getPerformedAt)
                .orElse(null);
        if (lastCare != null && lastCare.isAfter(since)) {
            if (lastCare.isAfter(forecast.getMeasuredAt())) {
                return false;
            }
            since = lastCare;
        }
        return !forecastRepository.existsByPondIdAndPreventiveTrueAndLimitTypeAndMeasuredAtBetween(
                forecast.getPondId(), forecast.getLimitType(), since, forecast.getMeasuredAt());
    }

    private void warn(Pond pond, PhForecast forecast) {
        Long ownerId = farmRepository.findById(pond.getFarmId()).map(Farm::getOwnerId).orElse(null);
        List<Long> recipients = Stream.of(pond.getAssignedOperatorId(), ownerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        try {
            eventPublisher.publishEvent(new PreventivePhRiskDetectedEvent(
                    pond.getId(), recipients, messageFor(pond, forecast), forecast.getObservedPh()));
        } catch (RuntimeException e) {
            // The forecast is already stored; a failed warning must not reject it.
            log.warn("Could not send the preventive warning of pond {}: {}", pond.getId(), e.getMessage());
        }
    }

    private String messageFor(Pond pond, PhForecast forecast) {
        StringBuilder message = new StringBuilder("Aviso preventivo en ").append(pond.getName()).append(": ");
        if (forecast.getLimitValue() != null) {
            String bound = "MIN".equals(forecast.getLimitType()) ? "mínimo" : "máximo";
            message.append(String.format(Locale.ROOT, "el pH podría llegar al %s (%.2f)",
                    bound, forecast.getLimitValue()));
        } else {
            message.append("el pH podría salir del rango permitido");
        }
        if (forecast.getTargetAt() != null) {
            long seconds = Duration.between(forecast.getMeasuredAt(), forecast.getTargetAt()).getSeconds();
            message.append(" en unos ").append(Math.max(1, (seconds + 59) / 60)).append(" min");
        }
        message.append(String.format(Locale.ROOT, ". pH actual: %.2f.", forecast.getObservedPh()));
        return message.toString();
    }
}
