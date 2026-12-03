package io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories;

import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.DeviceCommand;
import io.github.rafaviv.yakubackend.edge.domain.model.valueobjects.CommandStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeviceCommandRepository extends JpaRepository<DeviceCommand, Long> {
    Optional<DeviceCommand> findByCommandIdAndFarmId(String commandId, Long farmId);

    List<DeviceCommand> findByFarmIdAndStatusOrderByCreatedAtAscIdAsc(Long farmId, CommandStatus status);

    List<DeviceCommand> findByEquipmentIdAndStatus(Long equipmentId, CommandStatus status);

    List<DeviceCommand> findTop50ByPondIdOrderByCreatedAtDescIdDesc(Long pondId);
}
