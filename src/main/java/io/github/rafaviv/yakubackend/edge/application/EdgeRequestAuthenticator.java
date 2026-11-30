package io.github.rafaviv.yakubackend.edge.application;

import io.github.rafaviv.yakubackend.shared.security.InvalidReadingSignatureException;
import io.github.rafaviv.yakubackend.telemetry.application.internal.ReadingSignatureValidator;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Authenticates the Edge of a farm with an HMAC-SHA256 signature made with the farm token.
 * <ul>
 *   <li>POST: the signature covers the exact request body.</li>
 *   <li>GET: the signature covers {@code GET\n<path>\n<X-Timestamp>}.</li>
 * </ul>
 */
@Component
public class EdgeRequestAuthenticator {

    static final long TIMESTAMP_TOLERANCE_SECONDS = 300;

    private final ReadingSignatureValidator signatureValidator;

    private final EdgeConnectionService connectionService;

    public EdgeRequestAuthenticator(ReadingSignatureValidator signatureValidator,
                                    EdgeConnectionService connectionService) {
        this.connectionService = connectionService;
        this.signatureValidator = signatureValidator;
    }

    /** @return the authenticated farm id */
    public Long authenticatePost(String farmIdHeader, String signature, String rawBody) {
        return verify(farmIdHeader, signature, rawBody);
    }

    /** @return the authenticated farm id */
    public Long authenticateGet(String farmIdHeader, String signature, String timestampHeader, String path) {
        long timestamp;
        try {
            timestamp = Long.parseLong(String.valueOf(timestampHeader).trim());
        } catch (NumberFormatException e) {
            throw rejected();
        }
        long now = Instant.now().getEpochSecond();
        if (timestamp < now - TIMESTAMP_TOLERANCE_SECONDS || timestamp > now + TIMESTAMP_TOLERANCE_SECONDS) {
            throw rejected();
        }
        return verify(farmIdHeader, signature, "GET\n" + path + "\n" + timestampHeader.trim());
    }

    private Long verify(String farmIdHeader, String signature, String payload) {
        if (farmIdHeader == null || signature == null || signature.isBlank() || payload == null) {
            throw rejected();
        }
        Long farmId;
        try {
            farmId = Long.parseLong(farmIdHeader.trim());
        } catch (NumberFormatException e) {
            throw rejected();
        }
        if (!signatureValidator.isValid(farmId, payload, signature)) {
            throw rejected();
        }
        connectionService.seen(farmId);
        return farmId;
    }

    private InvalidReadingSignatureException rejected() {
        return new InvalidReadingSignatureException("Invalid or missing HMAC signature");
    }
}
