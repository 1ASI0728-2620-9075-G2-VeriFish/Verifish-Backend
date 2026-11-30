package io.github.rafaviv.yakubackend.telemetry.application.outboundservices.acl;

import java.util.Optional;

/**
 * Port for the Telemetry Bounded Context to communicate with external Equipment Context.
 * Resolves necessary information without coupling to Equipment's internal structures.
 */
public interface ExternalEquipmentService {
    
    /**
     * Retrieves the species name assigned to a specific pond.
     *
     * @param pondId The identifier of the pond
     * @return The species name as a plain string (e.g., "TRUCHA", "TILAPIA")
     */
    String getSpeciesByPondId(Long pondId);

    /**
     * Retrieves the user ID of the owner of a specific pond.
     *
     * @param pondId The identifier of the pond
     * @return The user ID of the owner
     */
    Long getUserIdByPondId(Long pondId);

    /**
     * Retrieves the operator ID assigned to a specific pond.
     * If no operator is assigned, it falls back to the owner ID.
     *
     * @param pondId The identifier of the pond
     * @return The user ID of the operator or owner
     */
    Long getOperatorIdByPondId(Long pondId);

    /**
     * Retrieves the farm ID to which a specific pond belongs.
     *
     * @param pondId The identifier of the pond
     * @return Optional containing the farmId if the pond exists, empty otherwise
     */
    Optional<Long> getFarmIdByPondId(Long pondId);

    /**
     * Retrieves the farm secret token used to sign telemetry payloads.
     *
     * @param farmId The identifier of the farm
     * @return Optional containing the farmToken if the farm exists, empty otherwise
     */
    Optional<String> getFarmTokenByFarmId(Long farmId);

    /**
     * Retrieves the operator explicitly assigned to a pond, without falling back to the owner.
     *
     * @param pondId The identifier of the pond
     * @return Optional containing the operator id, empty if the pond has none
     */
    Optional<Long> getAssignedOperatorIdByPondId(Long pondId);
}
