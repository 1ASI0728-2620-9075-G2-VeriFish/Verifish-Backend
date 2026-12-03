package io.github.rafaviv.yakubackend.traceability.interfaces.rest;

import io.github.rafaviv.yakubackend.traceability.application.internal.queryservices.VerificationService;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.TraceCertificate;
import io.github.rafaviv.yakubackend.traceability.interfaces.rest.resources.TraceabilityResources.AnchorResource;
import io.github.rafaviv.yakubackend.traceability.interfaces.rest.resources.TraceabilityResources.VerificationResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Destination of the QR. It needs no session and shows no internal identifier. */
@RestController
@RequestMapping("/api/v1/public/verify")
@Tag(name = "Public verification")
public class PublicVerificationController {

    private final VerificationService verificationService;
    private final String explorerTxUrl;

    public PublicVerificationController(VerificationService verificationService,
                                        @Value("${trace.explorer-tx-url:https://amoy.polygonscan.com/tx/}")
                                        String explorerTxUrl) {
        this.verificationService = verificationService;
        this.explorerTxUrl = explorerTxUrl;
    }

    @GetMapping("/{publicCode}")
    @Operation(summary = "Verify a certificate from its QR code")
    public VerificationResource verify(@PathVariable String publicCode) {
        VerificationService.Result result = verificationService.verify(publicCode);
        TraceCertificate certificate = result.certificate();
        String explorer = certificate.getTxHash() == null ? null : explorerTxUrl + certificate.getTxHash();
        return new VerificationResource(result.status(), result.integrityOk(), certificate.getIssuedAt().toString(),
                certificate.getContentHash(),
                new AnchorResource(certificate.getAnchorStatus().name(), certificate.getNetwork(),
                        certificate.getTxHash(), certificate.getBlockNumber(), certificate.getContractAddress(),
                        explorer),
                result.content());
    }
}
