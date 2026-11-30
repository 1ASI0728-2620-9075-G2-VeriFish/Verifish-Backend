package io.github.rafaviv.yakubackend.edge.interfaces.rest.resources;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.DeviceCommand;

import java.time.Instant;
import java.util.List;

public final class EdgeCommandResources {

    private EdgeCommandResources() {
    }

    /** Orders waiting for the Edge. */
    public record PendingCommands(List<PendingCommand> commands) {
    }

    public record PendingCommand(String commandId, String deviceId, String command, Instant expiresAt) {
        public static PendingCommand from(DeviceCommand c) {
            return new PendingCommand(c.getCommandId(), c.getDeviceId(), c.getCommand(), c.getExpiresAt());
        }
    }

    /** Result of queuing or confirming an order. */
    public record CommandState(String commandId, String status) {
        public static CommandState from(DeviceCommand c) {
            return new CommandState(c.getCommandId(), c.getStatus().name());
        }
    }

    /** Order as listed to the users of the farm. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PondCommand(String commandId, String command, String status, Instant createdAt,
                              Instant expiresAt, Instant executedAt) {
        public static PondCommand from(DeviceCommand c) {
            return new PondCommand(c.getCommandId(), c.getCommand(), c.getStatus().name(), c.getCreatedAt(),
                    c.getExpiresAt(), c.getExecutedAt());
        }
    }
}
