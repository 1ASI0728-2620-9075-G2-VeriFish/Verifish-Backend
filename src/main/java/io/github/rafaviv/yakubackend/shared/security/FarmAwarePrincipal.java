package io.github.rafaviv.yakubackend.shared.security;

/**
 * Contract for security principals that carry a tenant farm identifier.
 */
public interface FarmAwarePrincipal {

    Long getFarmId();

    /** The user id, or null when the principal does not represent a stored user. */
    default Long getId() {
        return null;
    }
}

