package io.github.rafaviv.yakubackend.telemetry.infrastructure.scheduling;

import io.github.rafaviv.yakubackend.telemetry.application.internal.commandservices.TelemetryAggregationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.LocalDateTime;

/**
 * Keeps the historical data up to date. Designed for a single application instance.
 * The first run also summarises readings stored in previous days.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "telemetry.aggregation.enabled", havingValue = "true", matchIfMissing = true)
public class TelemetryAggregationScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(TelemetryAggregationScheduler.class);

    private final TelemetryAggregationService aggregationService;
    private final int backfillDays;
    private boolean backfillPending = true;

    public TelemetryAggregationScheduler(TelemetryAggregationService aggregationService,
                                         @Value("${telemetry.aggregation.backfill-days:90}") int backfillDays) {
        this.aggregationService = aggregationService;
        this.backfillDays = backfillDays;
    }

    @Scheduled(initialDelayString = "${telemetry.aggregation.initial-delay-ms:60000}",
            fixedDelayString = "${telemetry.aggregation.interval-ms:300000}")
    public void run() {
        LocalDateTime now = LocalDateTime.now();
        if (backfillPending) {
            // One day at a time to bound memory use.
            for (int daysAgo = backfillDays; daysAgo > 0; daysAgo--) {
                aggregationService.aggregate(now.minusDays(daysAgo), now.minusDays(daysAgo - 1L));
            }
            backfillPending = false;
            LOGGER.info("Historical telemetry backfill completed for the last {} days", backfillDays);
        }
        // The previous hour is included to pick up readings received after its last run.
        aggregationService.aggregate(now.minusHours(1), now);
    }
}
