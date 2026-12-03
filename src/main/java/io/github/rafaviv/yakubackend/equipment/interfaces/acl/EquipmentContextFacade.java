package io.github.rafaviv.yakubackend.equipment.interfaces.acl;

import io.github.rafaviv.yakubackend.shared.security.FarmOwnershipResolver;

import java.util.Optional;

/**
 * Facade for the Equipment Bounded Context.
 * Exposes internal functionalities to other bounded contexts in a decoupled way.
 */
public interface EquipmentContextFacade extends FarmOwnershipResolver {
    Long getPondIdByDeviceId(String deviceId);

    /**
     * Resolves the pond of an IoT device that belongs to a farm.
     *
     * @throws io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException if the farm has no such device
     * @throws IllegalArgumentException if the device is not linked to any pond
     */
    Long getPondIdByDeviceId(Long farmId, String deviceId);

    @Override
    Optional<Long> findFarmIdByOwnerId(Long ownerId);
}
