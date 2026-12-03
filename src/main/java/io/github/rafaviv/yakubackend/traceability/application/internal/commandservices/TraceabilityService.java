package io.github.rafaviv.yakubackend.traceability.application.internal.commandservices;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Farm;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Pond;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.FarmRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.PondRepository;
import io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException;
import io.github.rafaviv.yakubackend.shared.security.FarmAccessGuard;
import io.github.rafaviv.yakubackend.traceability.application.internal.outboundservices.WaterQualityReader;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.Batch;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.TraceCertificate;
import io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects.BatchStatus;
import io.github.rafaviv.yakubackend.traceability.domain.services.CanonicalSerializer;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.BatchRepository;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.TraceCertificateRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Registers batches and harvests, and issues the certificate of a harvested batch. */
@Service
public class TraceabilityService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final BatchRepository batchRepository;
    private final TraceCertificateRepository certificateRepository;
    private final PondRepository pondRepository;
    private final FarmRepository farmRepository;
    private final WaterQualityReader waterQualityReader;
    private final FarmAccessGuard farmAccessGuard;
    private final double minCoveragePercent;

    public TraceabilityService(BatchRepository batchRepository, TraceCertificateRepository certificateRepository,
                               PondRepository pondRepository, FarmRepository farmRepository,
                               WaterQualityReader waterQualityReader, FarmAccessGuard farmAccessGuard,
                               @Value("${trace.min-coverage-percent:0}") double minCoveragePercent) {
        this.batchRepository = batchRepository;
        this.certificateRepository = certificateRepository;
        this.pondRepository = pondRepository;
        this.farmRepository = farmRepository;
        this.waterQualityReader = waterQualityReader;
        this.farmAccessGuard = farmAccessGuard;
        this.minCoveragePercent = minCoveragePercent;
    }

    @Transactional
    public Batch registerBatch(Long pondId, Instant sowingDate, Integer initialQuantity) {
        if (pondId == null) {
            throw new IllegalArgumentException("pondId is required");
        }
        Pond pond = pondRepository.findById(pondId)
                .orElseThrow(() -> new ResourceNotFoundException("Pond not found: " + pondId));
        farmAccessGuard.requireSameFarm(pond.getFarmId());
        if (batchRepository.existsByPondIdAndStatus(pondId, BatchStatus.ACTIVE)) {
            throw new IllegalStateException("The pond already has an active batch");
        }
        Instant now = Instant.now();
        return batchRepository.save(Batch.sow(pond.getFarmId(), pondId, pond.getName(), pond.getSpecies().name(),
                sowingDate == null ? now : sowingDate, initialQuantity, now));
    }

    @Transactional
    public Batch registerHarvest(Long batchId, Instant harvestedAt, Double biomassKg, Integer accumulatedMortality,
                                 Double harvestTemperature) {
        Batch batch = ownedBatch(batchId);
        Instant now = Instant.now();
        batch.registerHarvest(harvestedAt == null ? now : harvestedAt, biomassKg, accumulatedMortality,
                harvestTemperature, now);
        return batchRepository.save(batch);
    }

    @Transactional
    public TraceCertificate issueCertificate(Long batchId) {
        Batch batch = ownedBatch(batchId);
        if (certificateRepository.findByBatchId(batchId).isPresent()) {
            throw new IllegalStateException("The batch already has a certificate");
        }
        if (batch.getStatus() != BatchStatus.HARVESTED) {
            throw new IllegalStateException("The batch must be harvested before issuing its certificate");
        }
        WaterQualityReader.Summary quality = waterQualityReader.summarize(
                batch.getPondId(), batch.getSowingDate(), batch.getHarvestedAt());
        if (quality.coveragePercent() < minCoveragePercent) {
            throw new IllegalStateException("There is not enough data to certify this batch: coverage "
                    + quality.coveragePercent() + "% (minimum " + minCoveragePercent + "%)");
        }

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String contentJson = CanonicalSerializer.toCanonicalJson(content(batch, quality, now));
        TraceCertificate certificate = certificateRepository.save(TraceCertificate.issue(batchId,
                batch.getFarmId(), newPublicCode(), contentJson, CanonicalSerializer.sha256Hex(contentJson), now));
        batch.markCertified();
        batchRepository.save(batch);
        return certificate;
    }

    /** Puts a certificate whose anchoring failed back in the queue. */
    @Transactional
    public TraceCertificate retryAnchor(Long certificateId) {
        TraceCertificate certificate = certificateRepository.findById(certificateId)
                .orElseThrow(() -> new ResourceNotFoundException("Certificate not found: " + certificateId));
        farmAccessGuard.requireSameFarm(certificate.getFarmId());
        certificate.retryAnchor(Instant.now());
        return certificateRepository.save(certificate);
    }

    @Transactional(readOnly = true)
    public Batch getBatch(Long batchId) {
        return ownedBatch(batchId);
    }

    @Transactional(readOnly = true)
    public List<Batch> batchesOfMyFarm() {
        return batchRepository.findByFarmIdOrderByIdDesc(farmAccessGuard.requireCurrentFarmId());
    }

    @Transactional(readOnly = true)
    public List<TraceCertificate> certificatesOfMyFarm() {
        return certificateRepository.findByFarmIdOrderByIdDesc(farmAccessGuard.requireCurrentFarmId());
    }

    private Batch ownedBatch(Long batchId) {
        Batch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Batch not found: " + batchId));
        farmAccessGuard.requireSameFarm(batch.getFarmId());
        return batch;
    }

    /** What is frozen and fingerprinted. It carries no internal identifier of the system. */
    private Map<String, Object> content(Batch batch, WaterQualityReader.Summary quality, Instant issuedAt) {
        Map<String, Object> batchData = new TreeMap<>();
        batchData.put("code", "LOT-" + batch.getId());
        batchData.put("species", batch.getSpecies());
        batchData.put("pond", batch.getPondName());
        batchData.put("sowingDate", batch.getSowingDate().toString());
        batchData.put("harvestDate", batch.getHarvestedAt().toString());
        batchData.put("initialQuantity", batch.getInitialQuantity());
        batchData.put("biomassKg", CanonicalSerializer.round2(batch.getBiomassKg()));
        batchData.put("accumulatedMortality", batch.getAccumulatedMortality());
        batchData.put("harvestTemperature", CanonicalSerializer.round2(batch.getHarvestTemperature()));

        Map<String, Object> farmData = new TreeMap<>();
        Farm farm = farmRepository.findById(batch.getFarmId()).orElse(null);
        farmData.put("name", farm == null ? "" : farm.getName());

        Map<String, Object> content = new TreeMap<>();
        content.put("version", 1);
        content.put("issuedAt", issuedAt.toString());
        content.put("batch", batchData);
        content.put("farm", farmData);
        content.put("waterQuality", quality.content());
        return content;
    }

    /** 128 random bits, URL safe: it cannot be guessed from other codes. */
    private static String newPublicCode() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
