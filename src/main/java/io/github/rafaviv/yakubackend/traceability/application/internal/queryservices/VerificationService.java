package io.github.rafaviv.yakubackend.traceability.application.internal.queryservices;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException;
import io.github.rafaviv.yakubackend.traceability.application.internal.outboundservices.AnchorGateway;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.TraceCertificate;
import io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects.AnchorStatus;
import io.github.rafaviv.yakubackend.traceability.domain.services.CanonicalSerializer;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.TraceCertificateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public check of a certificate. It recalculates the fingerprint of the stored content and, when the certificate
 * was anchored, asks the blockchain whether that fingerprint is registered.
 */
@Service
public class VerificationService {

    private static final Logger log = LoggerFactory.getLogger(VerificationService.class);

    /** Content intact and its fingerprint is registered in the blockchain. */
    public static final String VERIFIED = "VERIFIED";
    /** Content intact; the proof is not written in the blockchain yet. */
    public static final String PENDING_ANCHOR = "PENDING_ANCHOR";
    /** The content does not match its fingerprint. */
    public static final String ALTERED = "ALTERED";
    /** The fingerprint of the content is not registered in the blockchain. */
    public static final String NOT_ON_CHAIN = "NOT_ON_CHAIN";
    /** The blockchain could not be consulted now; nothing can be affirmed. */
    public static final String CHAIN_UNAVAILABLE = "CHAIN_UNAVAILABLE";

    private final TraceCertificateRepository certificateRepository;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<AnchorGateway> gatewayProvider;

    public VerificationService(TraceCertificateRepository certificateRepository, ObjectMapper objectMapper,
                               ObjectProvider<AnchorGateway> gatewayProvider) {
        this.certificateRepository = certificateRepository;
        this.objectMapper = objectMapper;
        this.gatewayProvider = gatewayProvider;
    }

    public record Result(String status, boolean integrityOk, TraceCertificate certificate, JsonNode content) {
    }

    @Transactional(readOnly = true)
    public Result verify(String publicCode) {
        TraceCertificate certificate = certificateRepository.findByPublicCode(publicCode)
                .orElseThrow(() -> new ResourceNotFoundException("Certificate not found"));
        String recalculated = CanonicalSerializer.sha256Hex(certificate.getContentJson());
        boolean integrityOk = recalculated.equals(certificate.getContentHash());
        return new Result(status(certificate, recalculated, integrityOk), integrityOk, certificate,
                parse(certificate.getContentJson()));
    }

    private String status(TraceCertificate certificate, String fingerprint, boolean integrityOk) {
        if (!integrityOk) {
            return ALTERED;
        }
        if (certificate.getAnchorStatus() != AnchorStatus.CONFIRMED) {
            return PENDING_ANCHOR;
        }
        AnchorGateway gateway = gatewayProvider.getIfAvailable();
        if (gateway == null) {
            return CHAIN_UNAVAILABLE;
        }
        try {
            return gateway.isAnchored(fingerprint) ? VERIFIED : NOT_ON_CHAIN;
        } catch (RuntimeException e) {
            log.warn("The blockchain could not be consulted: {}", e.getMessage());
            return CHAIN_UNAVAILABLE;
        }
    }

    private JsonNode parse(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            return objectMapper.createObjectNode();
        }
    }
}
