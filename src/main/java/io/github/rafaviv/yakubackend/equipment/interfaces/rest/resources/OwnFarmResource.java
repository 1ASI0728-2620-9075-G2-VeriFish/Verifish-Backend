package io.github.rafaviv.yakubackend.equipment.interfaces.rest.resources;

/** Farm data visible to any of its members. The farm token is deliberately excluded. */
public record OwnFarmResource(Long id, String name, Long ownerId, String address) {
}
