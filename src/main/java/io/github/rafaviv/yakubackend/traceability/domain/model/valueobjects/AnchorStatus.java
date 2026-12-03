package io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects;

/** State of the proof written in the blockchain for a certificate. */
public enum AnchorStatus {
    PENDING,
    CONFIRMED,
    FAILED
}
