package io.github.rafaviv.yakubackend.edge.application;

import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.DeviceCommand;
import io.github.rafaviv.yakubackend.edge.domain.model.valueobjects.CommandStatus;
import io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories.DeviceCommandRepository;
import io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Queue of actuator orders. The cloud never connects to the farm: the Edge polls and confirms. */
@Service
@Transactional
public class DeviceCommandService {

    private final DeviceCommandRepository repository;
    private final long timeToLiveSeconds;

    public DeviceCommandService(DeviceCommandRepository repository,
                                @Value("${edge.command-ttl-seconds:120}") long timeToLiveSeconds) {
        this.repository = repository;
        this.timeToLiveSeconds = timeToLiveSeconds;
    }

    /** Queues an order. While the same order is still pending it is returned instead of duplicated. */
    public DeviceCommand enqueue(Long farmId, Long pondId, Long equipmentId, String deviceId, String command) {
        Instant now = Instant.now();
        var pending = expireOverdue(
                repository.findByEquipmentIdAndStatus(equipmentId, CommandStatus.PENDING), now);
        return pending.stream()
                .filter(c -> c.getCommand().equals(command) && c.getPondId().equals(pondId))
                .findFirst()
                .orElseGet(() -> repository.save(new DeviceCommand(
                        farmId, pondId, equipmentId, deviceId, command, now, timeToLiveSeconds)));
    }

    /** Orders the Edge of a farm still has to execute, oldest first. */
    public List<DeviceCommand> pendingForFarm(Long farmId) {
        return expireOverdue(
                repository.findByFarmIdAndStatusOrderByCreatedAtAscIdAsc(farmId, CommandStatus.PENDING),
                Instant.now());
    }

    public DeviceCommand acknowledge(Long farmId, String commandId, CommandStatus result, Instant executedAt) {
        var command = repository.findByCommandIdAndFarmId(commandId, farmId)
                .orElseThrow(() -> new ResourceNotFoundException("Command not found: " + commandId));
        command.acknowledge(result, executedAt);
        return repository.save(command);
    }

    /** Latest orders of a pond, newest first. */
    public List<DeviceCommand> recentForPond(Long pondId) {
        var commands = repository.findTop50ByPondIdOrderByCreatedAtDescIdDesc(pondId);
        expireOverdue(commands, Instant.now());
        return commands;
    }

    /** Marks overdue orders as expired and returns the ones that remain pending. */
    private List<DeviceCommand> expireOverdue(List<DeviceCommand> commands, Instant now) {
        commands.stream().filter(c -> c.isOverdue(now)).forEach(c -> {
            c.expire();
            repository.save(c);
        });
        return commands.stream().filter(c -> c.getStatus() == CommandStatus.PENDING).toList();
    }
}
