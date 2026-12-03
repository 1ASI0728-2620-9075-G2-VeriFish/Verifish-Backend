package io.github.rafaviv.yakubackend.traceability.application.internal.queryservices;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.TraceCertificate;
import io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects.AnchorStatus;
import io.github.rafaviv.yakubackend.traceability.domain.services.CanonicalSerializer;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.TraceCertificateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public check of a certificate: it recalculates the fingerprint of the stored content and compares it. */
@Service
public class VerificationService {

    public static final String VERIFIED = "VERIFIED";
    public static final String PENDING_ANCHOR = "PENDING_ANCHOR";
    public static final String ALTERED = "ALTERED";

    private final TraceCertificateRepository certificateRepository;
    private final ObjectMapper objectMapper;

    public VerificationService(TraceCertificateRepository certificateRepository, ObjectMapper objectMapper) {
        this.certificateRepository = certificateRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * @param status VERIFIED: content intact and its fingerprint is in the blockchain;
     *               PENDING_ANCHOR: content intact, the proof is not written yet;
     *               ALTERED: the content does not match its fingerprint
     */
    public record Result(String status, boolean integrityOk, TraceCertificate certificate, JsonNode content) {
    }

    @Transactional(readOnly = true)
    public Result verify(String publicCode) {
        TraceCertificate certificate = certificateRepository.findByPublicCode(publicCode)
                .orElseThrow(() -> new ResourceNotFoundException("Certificate not found"));
        String recalculated = CanonicalSerializer.sha256Hex(certificate.getContentJson());
        boolean integrityOk = recalculated.equals(certificate.getContentHash());
        String status = !integrityOk ? ALTERED
                : certificate.getAnchorStatus() == AnchorStatus.CONFIRMED ? VERIFIED : PENDING_ANCHOR;
        return new Result(status, integrityOk, certificate, parse(certificate.getContentJson()));
    }

    private JsonNode parse(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            return objectMapper.createObjectNode();
        }
    }
}
