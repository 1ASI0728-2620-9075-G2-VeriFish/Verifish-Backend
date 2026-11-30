package io.github.rafaviv.yakubackend.equipment.interfaces.acl;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Farm;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.EquipmentRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.FarmRepository;
import org.springframework.stereotype.Service;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.DeviceCodes;
import io.github.rafaviv.yakubackend.shared.domain.exceptions.ResourceNotFoundException;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

@Service
public class EquipmentContextFacadeImpl implements EquipmentContextFacade {

    private final FarmRepository farmRepository;
    private final EquipmentRepository equipmentRepository;

    public EquipmentContextFacadeImpl(FarmRepository farmRepository,
                                      EquipmentRepository equipmentRepository) {
        this.farmRepository = farmRepository;
        this.equipmentRepository = equipmentRepository;
    }

    @Override
    public Long getPondIdByDeviceId(String deviceId) {
        return equipmentRepository.findByPhysicalCode(deviceId)
                .map(io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment::getPondId)
                .orElseGet(() -> equipmentRepository.findByPhysicalCode(deviceId + "-TEMP")
                        .map(io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment::getPondId)
                        .orElseThrow(() -> new IllegalArgumentException("Device not found or not linked to any pond: " + deviceId)));
    }

    @Override
    public Long getPondIdByDeviceId(Long farmId, String deviceId) {
        var components = equipmentRepository.findByFarmId(farmId).stream()
                .filter(e -> e.getPhysicalCode() != null)
                .filter(e -> e.getPhysicalCode().equals(deviceId)
                        || DeviceCodes.deviceIdOf(e.getPhysicalCode()).equals(deviceId))
                .toList();
        if (components.isEmpty()) {
            throw new ResourceNotFoundException("Device not found in this farm: " + deviceId);
        }
        return components.stream()
                .map(Equipment::getPondId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Device is not linked to any pond: " + deviceId));
    }

    @Override
    public Optional<Long> findFarmIdByOwnerId(Long ownerId) {
        if (ownerId == null) {
            return Optional.empty();
        }
        return farmRepository.findByOwnerId(ownerId).stream()
                .filter(farm -> farm.getId() != null)
                .min(Comparator.comparing(Farm::getId))
                .map(Farm::getId);
    }
}
