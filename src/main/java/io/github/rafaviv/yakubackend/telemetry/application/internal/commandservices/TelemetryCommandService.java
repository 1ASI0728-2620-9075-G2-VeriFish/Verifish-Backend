package io.github.rafaviv.yakubackend.telemetry.application.internal.commandservices;

import io.github.rafaviv.yakubackend.telemetry.domain.model.commands.ProcessGroupedTelemetryCommand;

public interface TelemetryCommandService {
    void handle(ProcessGroupedTelemetryCommand command);


    Long handle(io.github.rafaviv.yakubackend.telemetry.domain.model.commands.ConfigureThresholdCommand command);

    /** Stores readings already resolved to a pond, keeping the time at which they were measured (UTC). */
    void handle(ProcessGroupedTelemetryCommand command, Long pondId, java.time.LocalDateTime measuredAt);
}
