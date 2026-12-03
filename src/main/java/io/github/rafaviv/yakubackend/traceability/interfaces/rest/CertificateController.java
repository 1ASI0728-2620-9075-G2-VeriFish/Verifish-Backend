package io.github.rafaviv.yakubackend.traceability.interfaces.rest;

import io.github.rafaviv.yakubackend.traceability.application.internal.commandservices.TraceabilityService;
import io.github.rafaviv.yakubackend.traceability.interfaces.rest.resources.TraceabilityResources.CertificateResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/certificates")
@Tag(name = "Traceability certificates")
@PreAuthorize("hasRole('ADMIN')")
public class CertificateController {

    private final TraceabilityService service;

    public CertificateController(TraceabilityService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Certificates of my farm, newest first")
    public List<CertificateResource> list() {
        return service.certificatesOfMyFarm().stream().map(CertificateResource::from).toList();
    }
}
