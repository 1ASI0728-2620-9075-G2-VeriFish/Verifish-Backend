package io.github.rafaviv.yakubackend.traceability.interfaces.rest.resources;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.Batch;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.TraceCertificate;

public final class TraceabilityResources {

    private TraceabilityResources() {
    }

    /** @param sowingDate ISO-8601 UTC timestamp; now when omitted. */
    public record CreateBatch(Long pondId, String sowingDate, Integer initialQuantity) {
    }

    /** @param harvestedAt ISO-8601 UTC timestamp; now when omitted. */
    public record RegisterHarvest(String harvestedAt, Double biomassKg, Integer accumulatedMortality,
                                  Double harvestTemperature) {
    }

    public record BatchResource(Long id, Long pondId, String pondName, String species, String status,
                                String sowingDate, Integer initialQuantity, String harvestedAt, Double biomassKg,
                                Integer accumulatedMortality, Double harvestTemperature,
                                String certificatePublicCode) {
        public static BatchResource from(Batch batch, String certificatePublicCode) {
            return new BatchResource(batch.getId(), batch.getPondId(), batch.getPondName(), batch.getSpecies(),
                    batch.getStatus().name(), batch.getSowingDate().toString(), batch.getInitialQuantity(),
                    batch.getHarvestedAt() == null ? null : batch.getHarvestedAt().toString(),
                    batch.getBiomassKg(), batch.getAccumulatedMortality(), batch.getHarvestTemperature(),
                    certificatePublicCode);
        }
    }

    public record CertificateResource(Long id, Long batchId, String publicCode, String contentHash, String issuedAt,
                                      String anchorStatus, String txHash, String network, String verifyPath) {
        public static CertificateResource from(TraceCertificate certificate) {
            return new CertificateResource(certificate.getId(), certificate.getBatchId(),
                    certificate.getPublicCode(), certificate.getContentHash(), certificate.getIssuedAt().toString(),
                    certificate.getAnchorStatus().name(), certificate.getTxHash(), certificate.getNetwork(),
                    "/verify/" + certificate.getPublicCode());
        }
    }

    public record AnchorResource(String status, String network, String txHash, Long blockNumber,
                                 String contractAddress, String explorerUrl) {
    }

    /** What the buyer sees after scanning the QR. It has no internal identifiers. */
    public record VerificationResource(String status, boolean integrityOk, String issuedAt, String contentHash,
                                       AnchorResource anchor, JsonNode content) {
    }
}
