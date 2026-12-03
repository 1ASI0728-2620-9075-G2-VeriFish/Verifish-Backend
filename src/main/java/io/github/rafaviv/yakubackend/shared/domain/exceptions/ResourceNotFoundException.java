package io.github.rafaviv.yakubackend.shared.domain.exceptions;

/** The requested resource does not exist, or does not belong to the caller's farm. */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
