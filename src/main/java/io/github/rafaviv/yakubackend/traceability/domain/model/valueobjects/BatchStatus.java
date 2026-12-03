package io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects;

/** Life cycle of a batch: sown, harvested and finally certified. */
public enum BatchStatus {
    ACTIVE,
    HARVESTED,
    CERTIFIED
}
