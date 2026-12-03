package io.github.rafaviv.yakubackend.traceability.interfaces.rest;

import io.github.rafaviv.yakubackend.traceability.application.internal.commandservices.TraceabilityService;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.Batch;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.TraceCertificateRepository;
import io.github.rafaviv.yakubackend.traceability.interfaces.rest.resources.TraceabilityResources.BatchResource;
import io.github.rafaviv.yakubackend.traceability.interfaces.rest.resources.TraceabilityResources.CertificateResource;
import io.github.rafaviv.yakubackend.traceability.interfaces.rest.resources.TraceabilityResources.CreateBatch;
import io.github.rafaviv.yakubackend.traceability.interfaces.rest.resources.TraceabilityResources.RegisterHarvest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;

@RestController
@RequestMapping("/api/v1/batches")
@Tag(name = "Traceability batches")
@PreAuthorize("hasRole('ADMIN')")
public class BatchController {

    private final TraceabilityService service;
    private final TraceCertificateRepository certificateRepository;

    public BatchController(TraceabilityService service, TraceCertificateRepository certificateRepository) {
        this.service = service;
        this.certificateRepository = certificateRepository;
    }

    @PostMapping
    @Operation(summary = "Register the batch sown in a pond")
    public ResponseEntity<BatchResource> create(@RequestBody CreateBatch body) {
        Batch batch = service.registerBatch(body.pondId(), parseInstant(body.sowingDate(), "sowingDate"),
                body.initialQuantity());
        return ResponseEntity.status(HttpStatus.CREATED).body(resource(batch));
    }

    @GetMapping
    @Operation(summary = "Batches of my farm, newest first")
    public List<BatchResource> list() {
        return service.batchesOfMyFarm().stream().map(this::resource).toList();
    }

    @GetMapping("/{batchId}")
    @Operation(summary = "One batch of my farm")
    public BatchResource get(@PathVariable Long batchId) {
        return resource(service.getBatch(batchId));
    }

    @PostMapping("/{batchId}/harvest")
    @Operation(summary = "Register the harvest and close the cycle of the batch")
    public BatchResource harvest(@PathVariable Long batchId, @RequestBody RegisterHarvest body) {
        return resource(service.registerHarvest(batchId, parseInstant(body.harvestedAt(), "harvestedAt"),
                body.biomassKg(), body.accumulatedMortality(), body.harvestTemperature()));
    }

    @PostMapping("/{batchId}/certificate")
    @Operation(summary = "Issue the certificate of a harvested batch")
    public ResponseEntity<CertificateResource> issueCertificate(@PathVariable Long batchId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CertificateResource.from(service.issueCertificate(batchId)));
    }

    private BatchResource resource(Batch batch) {
        String code = certificateRepository.findByBatchId(batch.getId())
                .map(certificate -> certificate.getPublicCode()).orElse(null);
        return BatchResource.from(batch, code);
    }

    private Instant parseInstant(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(field + " must be an ISO-8601 UTC timestamp");
        }
    }
}
