package io.github.rafaviv.yakubackend.equipment.application.internal.commandservices;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment;
import io.github.rafaviv.yakubackend.equipment.domain.model.events.EquipmentRegistrationRequested;
import io.github.rafaviv.yakubackend.equipment.domain.model.events.SensorLinkedToPondEvent;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.EquipmentType;
import io.github.rafaviv.yakubackend.equipment.domain.services.EquipmentCommandService;
import io.github.rafaviv.yakubackend.equipment.infrastructure.events.SpringDomainEventPublisher;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.EquipmentRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.PondRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.List;
import java.util.ArrayList;
import io.github.rafaviv.yakubackend.shared.infrastructure.messaging.mqtt.MqttPublisherConfig.MqttPublisher;
import org.springframework.beans.factory.annotation.Autowired;
import io.github.rafaviv.yakubackend.edge.application.DeviceCommandService;
import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.DeviceCommand;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.DeviceCodes;

@Service
public class EquipmentCommandServiceImpl implements EquipmentCommandService {

    private final EquipmentRepository equipmentRepository;
    private final PondRepository pondRepository;
    private final SpringDomainEventPublisher eventPublisher;

    private final DeviceCommandService deviceCommandService;

    @Autowired(required = false)
    private MqttPublisher mqttPublisher;

    public EquipmentCommandServiceImpl(EquipmentRepository equipmentRepository, PondRepository pondRepository,
            SpringDomainEventPublisher eventPublisher, DeviceCommandService deviceCommandService) {
        this.deviceCommandService = deviceCommandService;
        this.equipmentRepository = equipmentRepository;
        this.pondRepository = pondRepository;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public Optional<Equipment> registerEquipment(EquipmentType type, String name, String physicalCode, Long farmId) {
        if (physicalCode != null && !physicalCode.isBlank()
                && equipmentRepository.existsByPhysicalCode(physicalCode)) {
            throw new IllegalStateException("Physical code already registered: " + physicalCode);
        }
        Equipment equipment = new Equipment(type, name, physicalCode, farmId);
        Equipment savedEquipment = equipmentRepository.save(equipment);

        eventPublisher.publish(new EquipmentRegistrationRequested(savedEquipment.getId()));

        return Optional.of(savedEquipment);
    }

    @Override
    public List<Equipment> registerIoTDevice(String deviceId, String deviceName, Long farmId) {
        if (deviceId == null || deviceId.isBlank()) {
            throw new IllegalArgumentException("deviceId is required");
        }
        List<String> expectedCodes = DeviceCodes.SUFFIXES.stream()
                .map(suffix -> deviceId + "-" + suffix)
                .toList();
        boolean alreadyExists = expectedCodes.stream()
                .anyMatch(code -> equipmentRepository.findByPhysicalCode(code).isPresent())
                || equipmentRepository.findByPhysicalCode(deviceId).isPresent();
        if (alreadyExists) {
            throw new IllegalStateException("IoT device already exists with deviceId: " + deviceId);
        }

        List<Equipment> createdEquipments = new ArrayList<>();

        // 1. Bomba 1
        createdEquipments.add(
                registerEquipment(EquipmentType.ACTUATOR, deviceName + " - Bomba 1", deviceId + "-B1", farmId).get());
        // 2. Bomba 2
        createdEquipments.add(
                registerEquipment(EquipmentType.ACTUATOR, deviceName + " - Bomba 2", deviceId + "-B2", farmId).get());
        // 3. Sensor de Temperatura
        createdEquipments
                .add(registerEquipment(EquipmentType.SENSOR, deviceName + " - Sensor Temp", deviceId + "-TEMP", farmId)
                        .get());
        // 4. Sensor de Turbidez
        createdEquipments
                .add(registerEquipment(EquipmentType.SENSOR, deviceName + " - Sensor Turb", deviceId + "-TURB", farmId)
                        .get());

        // 5. Sensor de pH
        createdEquipments
                .add(registerEquipment(EquipmentType.SENSOR, deviceName + " - Sensor pH", deviceId + "-PH", farmId)
                        .get());

        return createdEquipments;
    }

    @Override
    public Optional<Equipment> linkEquipmentToPond(Long equipmentId, Long pondId) {
        var equipment = equipmentRepository.findById(equipmentId)
                .orElseThrow(() -> new IllegalArgumentException("Equipment not found"));
        var pond = pondRepository.findById(pondId)
                .orElseThrow(() -> new IllegalArgumentException("Pond not found"));

        equipment.linkToPond(pond.getId());
        Equipment savedEquipment = equipmentRepository.save(equipment);

        if (savedEquipment.getType() == EquipmentType.SENSOR) {
            eventPublisher.publish(new SensorLinkedToPondEvent(savedEquipment.getId(), pond.getId()));
        }

        // Check if it's an IoT device piece and link the rest automatically
        String physicalCode = savedEquipment.getPhysicalCode();
        if (DeviceCodes.isComponent(physicalCode)) {
            String deviceId = DeviceCodes.deviceIdOf(physicalCode);
            List<Equipment> farmEquipment = equipmentRepository.findByFarmId(savedEquipment.getFarmId());
            for (Equipment eq : farmEquipment) {
                if (DeviceCodes.isComponent(eq.getPhysicalCode())
                        && DeviceCodes.deviceIdOf(eq.getPhysicalCode()).equals(deviceId)
                        && !eq.getId().equals(savedEquipment.getId())) {
                    if (eq.getPondId() == null || !eq.getPondId().equals(pond.getId())) {
                        eq.linkToPond(pond.getId());
                        equipmentRepository.save(eq);
                        if (eq.getType() == EquipmentType.SENSOR) {
                            eventPublisher.publish(new SensorLinkedToPondEvent(eq.getId(), pond.getId()));
                        }
                    }
                }
            }
            // Publicar el routing a MQTT
            if (mqttPublisher != null) {
                try {
                    String speciesStr = pond.getSpecies().name();
                    mqttPublisher.publishToMqtt("yaku/config/devices/" + deviceId, speciesStr);
                } catch (Exception e) {
                    System.err.println("Failed to publish MQTT routing: " + e.getMessage());
                }
            }
        }

        return Optional.of(savedEquipment);
    }

    @Override
    public void deleteEquipment(Long equipmentId) {
        if (!equipmentRepository.existsById(equipmentId)) {
            throw new IllegalArgumentException("Equipment not found with id: " + equipmentId);
        }
        equipmentRepository.deleteById(equipmentId);
    }

    @Override
    public DeviceCommand executeRemoteCommand(Long equipmentId) {
        var equipment = equipmentRepository.findById(equipmentId)
                .orElseThrow(() -> new IllegalArgumentException("Equipment not found"));

        if (equipment.getType() != EquipmentType.ACTUATOR) {
            throw new IllegalArgumentException("Equipment is not an actuator");
        }

        String physicalCode = equipment.getPhysicalCode();
        if (physicalCode == null || !physicalCode.matches(".*-(B1|B2)$")) {
            throw new IllegalArgumentException("Equipment physical code does not support remote activation");
        }
        if (equipment.getPondId() == null) {
            throw new IllegalArgumentException("Equipment is not linked to any pond");
        }

        String command = physicalCode.endsWith("-B1") ? "PUMP1_ON" : "PUMP2_ON";
        return deviceCommandService.enqueue(equipment.getFarmId(), equipment.getPondId(), equipment.getId(),
                DeviceCodes.deviceIdOf(physicalCode), command);
    }
}
