package io.github.rafaviv.yakubackend.traceability.application.internal.outboundservices;

/** Writes and reads certificate fingerprints in the blockchain registry. */
public interface AnchorGateway {

    /** @param blockNumber block in which the transaction was mined */
    record Receipt(String txHash, Long blockNumber) {
    }

    String network();

    String contractAddress();

    /** @param fingerprintHex SHA-256 in hexadecimal (64 characters) */
    boolean isAnchored(String fingerprintHex);

    /** Sends the fingerprint and waits until it is mined. Throws if the transaction fails or times out. */
    Receipt anchor(String fingerprintHex);
}
