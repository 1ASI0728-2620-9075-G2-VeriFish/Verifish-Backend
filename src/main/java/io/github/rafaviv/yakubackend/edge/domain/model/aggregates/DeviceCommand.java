package io.github.rafaviv.yakubackend.edge.domain.model.aggregates;

import io.github.rafaviv.yakubackend.edge.domain.model.valueobjects.CommandStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** An actuator order waiting for the Edge to pick it up and confirm the result. */
@Entity
@Table(name = "device_commands")
@Getter
public class DeviceCommand {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String commandId;

    @Column(nullable = false)
    private Long farmId;

    @Column(nullable = false)
    private Long pondId;

    @Column(nullable = false)
    private Long equipmentId;

    @Column(nullable = false)
    private String deviceId;

    @Column(nullable = false)
    private String command;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CommandStatus status;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant executedAt;

    protected DeviceCommand() {
    }

    public DeviceCommand(Long farmId, Long pondId, Long equipmentId, String deviceId, String command,
                         Instant createdAt, long timeToLiveSeconds) {
        this.commandId = "c-" + UUID.randomUUID();
        this.farmId = farmId;
        this.pondId = pondId;
        this.equipmentId = equipmentId;
        this.deviceId = deviceId;
        this.command = command;
        this.status = CommandStatus.PENDING;
        this.createdAt = createdAt.truncatedTo(ChronoUnit.SECONDS);
        this.expiresAt = this.createdAt.plusSeconds(timeToLiveSeconds);
    }

    public boolean isOverdue(Instant now) {
        return status == CommandStatus.PENDING && !expiresAt.isAfter(now);
    }

    public void expire() {
        if (status == CommandStatus.PENDING) {
            status = CommandStatus.EXPIRED;
        }
    }

    /**
     * Records what the Edge reports. A late report still wins over EXPIRED because it describes what
     * really happened on the device; a repeated report does not change an already confirmed result.
     */
    public void acknowledge(CommandStatus result, Instant when) {
        if (status == CommandStatus.EXECUTED || status == CommandStatus.FAILED) {
            return;
        }
        status = result;
        executedAt = when.truncatedTo(ChronoUnit.SECONDS);
    }
}
