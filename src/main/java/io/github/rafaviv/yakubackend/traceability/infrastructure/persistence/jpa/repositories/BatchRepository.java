package io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories;

import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.Batch;
import io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects.BatchStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BatchRepository extends JpaRepository<Batch, Long> {

    boolean existsByPondIdAndStatus(Long pondId, BatchStatus status);

    List<Batch> findByFarmIdOrderByIdDesc(Long farmId);
}
