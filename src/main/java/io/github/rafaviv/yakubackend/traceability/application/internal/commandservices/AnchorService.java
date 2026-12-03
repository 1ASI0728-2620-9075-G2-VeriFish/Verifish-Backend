package io.github.rafaviv.yakubackend.traceability.application.internal.commandservices;

import io.github.rafaviv.yakubackend.traceability.application.internal.outboundservices.AnchorGateway;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.TraceCertificate;
import io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects.AnchorStatus;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.TraceCertificateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Writes the fingerprints of the issued certificates in the blockchain. The certificates themselves work as the
 * outbox: the ones PENDING whose next attempt is due are sent, and failures are retried with a growing delay.
 */
@Service
public class AnchorService {

    private static final Logger log = LoggerFactory.getLogger(AnchorService.class);

    private final TraceCertificateRepository certificateRepository;
    private final ObjectProvider<AnchorGateway> gatewayProvider;
    private final int maxAttempts;

    public AnchorService(TraceCertificateRepository certificateRepository,
                         ObjectProvider<AnchorGateway> gatewayProvider,
                         @Value("${trace.blockchain.max-attempts:8}") int maxAttempts) {
        this.certificateRepository = certificateRepository;
        this.gatewayProvider = gatewayProvider;
        this.maxAttempts = maxAttempts;
    }

    /** @return how many certificates were tried; 0 when the blockchain is not configured */
    public int processDue() {
        AnchorGateway gateway = gatewayProvider.getIfAvailable();
        if (gateway == null) {
            return 0;
        }
        List<TraceCertificate> due = certificateRepository
                .findTop20ByAnchorStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(AnchorStatus.PENDING,
                        Instant.now());
        for (TraceCertificate certificate : due) {
            process(gateway, certificate);
        }
        return due.size();
    }

    private void process(AnchorGateway gateway, TraceCertificate certificate) {
        Instant now = Instant.now();
        try {
            if (gateway.isAnchored(certificate.getContentHash())) {
                // A previous attempt was mined but its answer was lost: the proof is already there.
                certificate.markAnchored(null, null, gateway.contractAddress(), gateway.network(), now);
            } else {
                AnchorGateway.Receipt receipt = gateway.anchor(certificate.getContentHash());
                certificate.markAnchored(receipt.txHash(), receipt.blockNumber(), gateway.contractAddress(),
                        gateway.network(), now);
            }
            log.info("Certificate {} anchored", certificate.getId());
        } catch (RuntimeException e) {
            certificate.registerAnchorFailure(e.getClass().getSimpleName() + ": " + e.getMessage(), now,
                    maxAttempts);
            log.warn("Anchoring of certificate {} failed (attempt {}): {}", certificate.getId(),
                    certificate.getAnchorAttempts(), e.getMessage());
        }
        certificateRepository.save(certificate);
    }
}
