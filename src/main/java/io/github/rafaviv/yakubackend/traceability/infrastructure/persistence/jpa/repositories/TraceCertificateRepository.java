package io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories;

import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.TraceCertificate;
import io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects.AnchorStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface TraceCertificateRepository extends JpaRepository<TraceCertificate, Long> {

    Optional<TraceCertificate> findByPublicCode(String publicCode);

    Optional<TraceCertificate> findByBatchId(Long batchId);

    List<TraceCertificate> findByFarmIdOrderByIdDesc(Long farmId);

    /** Certificates waiting for their proof in the blockchain whose next attempt is due. */
    List<TraceCertificate> findTop20ByAnchorStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
            AnchorStatus anchorStatus, Instant now);
}
