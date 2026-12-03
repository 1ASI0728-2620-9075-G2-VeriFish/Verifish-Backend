package io.github.rafaviv.yakubackend.traceability.domain.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Writes the content of a certificate in a deterministic way and calculates its SHA-256 fingerprint. */
public final class CanonicalSerializer {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
            .configure(SerializationFeature.INDENT_OUTPUT, false);

    private CanonicalSerializer() {
    }

    /** JSON with the keys sorted and no spaces. */
    public static String toCanonicalJson(Object content) {
        try {
            return MAPPER.writeValueAsString(content);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The certificate content could not be serialized", e);
        }
    }

    /** SHA-256 of the text encoded as UTF-8, in lowercase hexadecimal (64 characters). */
    public static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** Rounds to two decimals so the same data always gives the same text. */
    public static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
