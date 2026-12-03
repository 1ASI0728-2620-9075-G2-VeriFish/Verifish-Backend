package io.github.rafaviv.yakubackend.notification;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Farm;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Pond;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.EquipmentType;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.Species;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.EquipmentRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.FarmRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.MaintenanceRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.PondRepository;
import io.github.rafaviv.yakubackend.iam.domain.model.aggregates.User;
import io.github.rafaviv.yakubackend.iam.domain.model.entities.Role;
import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.Email;
import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.HashedPassword;
import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.Roles;
import io.github.rafaviv.yakubackend.iam.infrastructure.persistence.jpa.repositories.RoleRepository;
import io.github.rafaviv.yakubackend.iam.infrastructure.persistence.jpa.repositories.UserRepository;
import io.github.rafaviv.yakubackend.iam.infrastructure.tokens.jwt.BearerTokenService;
import io.github.rafaviv.yakubackend.notification.infrastructure.persistance.jpa.NotificationJpaRepository;
import io.github.rafaviv.yakubackend.telemetry.application.internal.ReadingSignatureValidator;
import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.Threshold;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.ThresholdRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:alertrepeat;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false;MODE=PostgreSQL;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mqtt.MqttAutoConfiguration,org.springframework.boot.autoconfigure.integration.IntegrationAutoConfiguration",
        "spring.sql.init.mode=never",
        "mqtt.enabled=false"
})
class AlertRepetitionIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private FarmRepository farmRepository;
    @Autowired private PondRepository pondRepository;
    @Autowired private EquipmentRepository equipmentRepository;
    @Autowired private MaintenanceRepository maintenanceRepository;
    @Autowired private ThresholdRepository thresholdRepository;
    @Autowired private NotificationJpaRepository notificationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private BearerTokenService tokenService;

    private Farm farm;
    private Pond assigned;
    private Pond unassigned;
    private User admin;
    private User operator;
    private String adminJwt;
    private String operatorJwt;

    @BeforeEach
    void setUp() {
        notificationRepository.deleteAll();
        maintenanceRepository.deleteAll();
        equipmentRepository.deleteAll();
        pondRepository.deleteAll();
        farmRepository.deleteAll();
        userRepository.deleteAll();

        admin = user("care_admin", Roles.ADMIN);
        operator = user("care_operator", Roles.OPERATOR);
        farm = farmRepository.save(new Farm("Granja Cuidado", admin.getId(), "Lima"));

        assigned = new Pond(farm.getId(), "Estanque Norte", Species.TRUCHA, 500.0);
        assigned.assignOperator(operator.getId());
        assigned = pondRepository.save(assigned);
        unassigned = pondRepository.save(new Pond(farm.getId(), "Estanque Sur", Species.TRUCHA, 500.0));
        Equipment sensor = new Equipment(EquipmentType.SENSOR, "Temp", "CARE-1-TEMP", farm.getId());
        sensor.linkToPond(assigned.getId());
        equipmentRepository.save(sensor);

        if (!thresholdRepository.existsBySpecies(
                io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.Species.TRUCHA)) {
            thresholdRepository.save(new Threshold(
                    io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.Species.TRUCHA, 10.0, 18.0, 0.0, 25.0));
        }
        adminJwt = tokenService.generateToken(admin.getId(), "ADMIN", farm.getId());
        operatorJwt = tokenService.generateToken(operator.getId(), "OPERATOR", farm.getId());
    }

    private User user(String name, Roles role) {
        Role saved = roleRepository.findByName(role).orElseGet(() -> roleRepository.save(new Role(role)));
        User user = new User(name, new Email(name + "@yaku.com"), new HashedPassword("hashedPassword123"),
                "Nombre", "Prueba", true);
        user.addRole(saved);
        return userRepository.save(user);
    }

    private ResultActions as(String jwt, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt));
    }

    private ResultActions maintain(String jwt, Pond pond, String body) throws Exception {
        return as(jwt, post("/api/v1/ponds/{id}/maintenance", pond.getId())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void reading(double temperature, double turbidity) throws Exception {
        String body = "{\"deviceId\":\"CARE-1\",\"temperature\":" + temperature
                + ",\"turbidity\":" + turbidity + "}";
        mockMvc.perform(post("/api/v1/telemetry/manual-ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Farm-Id", farm.getId())
                        .header("X-Signature",
                                ReadingSignatureValidator.computeHmacSha256Hex(farm.getFarmToken(), body))
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A persisting violation is announced once, again if it gets worse or after a maintenance")
    void persistingViolationIsAnnouncedOnce() throws Exception {
        reading(25.0, 5.0);
        reading(25.1, 5.0);
        reading(25.2, 5.0);
        assertEquals(1, notificationRepository.count());

        // Two parameters out of range: critical, for the administrator and the operator.
        reading(25.0, 40.0);
        reading(25.0, 41.0);
        assertEquals(3, notificationRepository.count());

        maintain(operatorJwt, assigned, "{\"type\":\"WATER_CHANGE\",\"performedAt\":\""
                + Instant.now().plusSeconds(2) + "\"}").andExpect(status().isCreated());
        reading(25.0, 5.0);
        assertEquals(4, notificationRepository.count());
    }
}
