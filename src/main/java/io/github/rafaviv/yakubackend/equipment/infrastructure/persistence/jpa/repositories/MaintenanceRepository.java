package io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.MaintenanceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MaintenanceRepository extends JpaRepository<MaintenanceRecord, Long> {
    List<MaintenanceRecord> findByPondIdOrderByPerformedAtDescIdDesc(Long pondId);

    Optional<MaintenanceRecord> findFirstByPondIdOrderByPerformedAtDescIdDesc(Long pondId);
}
