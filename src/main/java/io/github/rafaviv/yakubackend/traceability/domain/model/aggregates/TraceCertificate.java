package io.github.rafaviv.yakubackend.traceability.domain.model.aggregates;

import io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects.AnchorStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Certificate of a batch. Its content is frozen when it is issued and never edited; only the proof written in
 * the blockchain changes. The anchor fields also work as the outbox of the worker that writes the proof.
 */
@Entity
@Table(name = "trace_certificates",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_trace_certificate_batch", columnNames = "batch_id"),
                @UniqueConstraint(name = "uk_trace_certificate_code", columnNames = "public_code")},
        indexes = @Index(name = "idx_trace_certificate_anchor", columnList = "anchor_status, next_attempt_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TraceCertificate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "batch_id", nullable = false)
    private Long batchId;

    @Column(name = "farm_id", nullable = false)
    private Long farmId;

    /** Opaque code of the QR. It does not reveal any internal identifier. */
    @Column(name = "public_code", nullable = false, length = 64)
    private String publicCode;

    /** Canonical JSON that was hashed. */
    @Column(name = "content_json", nullable = false, length = 20000)
    private String contentJson;

    /** SHA-256 of {@link #contentJson}, in lowercase hexadecimal. */
    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "anchor_status", nullable = false)
    private AnchorStatus anchorStatus;

    @Column(name = "anchor_attempts", nullable = false)
    private int anchorAttempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 300)
    private String lastError;

    @Column(name = "tx_hash", length = 80)
    private String txHash;

    @Column(name = "block_number")
    private Long blockNumber;

    @Column(name = "contract_address", length = 64)
    private String contractAddress;

    @Column(length = 40)
    private String network;

    @Column(name = "anchored_at")
    private Instant anchoredAt;

    public static TraceCertificate issue(Long batchId, Long farmId, String publicCode, String contentJson,
                                         String contentHash, Instant now) {
        if (batchId == null || farmId == null || publicCode == null || contentJson == null || contentHash == null) {
            throw new IllegalArgumentException("A certificate needs its batch, farm, code and content");
        }
        TraceCertificate certificate = new TraceCertificate();
        certificate.batchId = batchId;
        certificate.farmId = farmId;
        certificate.publicCode = publicCode;
        certificate.contentJson = contentJson;
        certificate.contentHash = contentHash;
        certificate.issuedAt = now.truncatedTo(ChronoUnit.SECONDS);
        certificate.anchorStatus = AnchorStatus.PENDING;
        certificate.anchorAttempts = 0;
        certificate.nextAttemptAt = now;
        return certificate;
    }

    public void markAnchored(String txHash, Long blockNumber, String contractAddress, String network, Instant now) {
        this.anchorStatus = AnchorStatus.CONFIRMED;
        this.txHash = txHash;
        this.blockNumber = blockNumber;
        this.contractAddress = contractAddress;
        this.network = network;
        this.anchoredAt = now.truncatedTo(ChronoUnit.SECONDS);
        this.nextAttemptAt = null;
        this.lastError = null;
    }

    /** Records a failed attempt. It is retried with a growing delay until the limit, then marked FAILED. */
    public void registerAnchorFailure(String error, Instant now, int maxAttempts) {
        this.anchorAttempts++;
        this.lastError = error == null ? null : error.substring(0, Math.min(error.length(), 300));
        if (anchorAttempts >= maxAttempts) {
            this.anchorStatus = AnchorStatus.FAILED;
            this.nextAttemptAt = null;
        } else {
            long seconds = Math.min(3600L, 30L * (1L << Math.min(anchorAttempts, 7)));
            this.nextAttemptAt = now.plus(Duration.ofSeconds(seconds));
        }
    }

    /** Puts a failed certificate back in the queue, for example after fixing the configuration. */
    public void retryAnchor(Instant now) {
        if (anchorStatus == AnchorStatus.FAILED) {
            this.anchorStatus = AnchorStatus.PENDING;
            this.anchorAttempts = 0;
            this.nextAttemptAt = now;
        }
    }
}
