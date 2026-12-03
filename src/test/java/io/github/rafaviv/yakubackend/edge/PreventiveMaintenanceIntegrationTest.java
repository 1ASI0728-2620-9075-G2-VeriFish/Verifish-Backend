package io.github.rafaviv.yakubackend.edge;

import io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories.PhForecastRepository;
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
import io.github.rafaviv.yakubackend.notification.infrastructure.persistance.jpa.NotificationEntity;
import io.github.rafaviv.yakubackend.notification.infrastructure.persistance.jpa.NotificationJpaRepository;
import io.github.rafaviv.yakubackend.telemetry.application.internal.ReadingSignatureValidator;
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
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:preventive;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false;MODE=PostgreSQL;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mqtt.MqttAutoConfiguration,org.springframework.boot.autoconfigure.integration.IntegrationAutoConfiguration",
        "spring.sql.init.mode=never",
        "mqtt.enabled=false"
})
class PreventiveMaintenanceIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private FarmRepository farmRepository;
    @Autowired private PondRepository pondRepository;
    @Autowired private EquipmentRepository equipmentRepository;
    @Autowired private MaintenanceRepository maintenanceRepository;
    @Autowired private PhForecastRepository forecastRepository;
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
        forecastRepository.deleteAll();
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
        Equipment sensor = new Equipment(EquipmentType.SENSOR, "pH", "CARE-1-PH", farm.getId());
        sensor.linkToPond(assigned.getId());
        equipmentRepository.save(sensor);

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

    private ResultActions edgeConfig() throws Exception {
        String path = "/api/v1/edge/config";
        long timestamp = Instant.now().getEpochSecond();
        return mockMvc.perform(get(path)
                .header("X-Farm-Id", farm.getId())
                .header("X-Timestamp", timestamp)
                .header("X-Signature", ReadingSignatureValidator.computeHmacSha256Hex(
                        farm.getFarmToken(), "GET\n" + path + "\n" + timestamp)));
    }

    private void forecast(String id, Instant measuredAt, boolean preventive) throws Exception {
        String body = "{\"forecastId\":\"" + id + "\",\"pondId\":" + assigned.getId()
                + ",\"deviceId\":\"CARE-1\",\"measuredAt\":\"" + measuredAt + "\",\"observedPh\":7.6,"
                + "\"predictedPh\":8.0,"
                + (preventive
                ? "\"targetAt\":\"" + measuredAt.plusSeconds(180) + "\",\"limit\":8.0,\"limitType\":\"MAX\","
                : "")
                + "\"preventive\":" + preventive + ",\"modelVersion\":\"ph-lr-1\"}";
        mockMvc.perform(post("/api/v1/edge/forecasts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Farm-Id", farm.getId())
                        .header("X-Signature",
                                ReadingSignatureValidator.computeHmacSha256Hex(farm.getFarmToken(), body))
                        .content(body))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    @DisplayName("The assigned operator registers a maintenance and the Edge receives its date")
    void maintenanceIsRecordedAndReachesTheEdge() throws Exception {
        edgeConfig().andExpect(jsonPath("$.ponds[0].lastCareAt").isEmpty());

        maintain(operatorJwt, assigned,
                "{\"type\":\"WATER_CHANGE\",\"notes\":\"Cambio parcial\",\"performedAt\":\"2026-01-15T10:20:30Z\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.pondId").value(assigned.getId()))
                .andExpect(jsonPath("$.userId").value(operator.getId()))
                .andExpect(jsonPath("$.performedAt").value("2026-01-15T10:20:30Z"));
        maintain(adminJwt, assigned,
                "{\"type\":\"FILTER_CLEANING\",\"performedAt\":\"2026-01-16T08:00:00Z\"}")
                .andExpect(status().isCreated());

        as(operatorJwt, get("/api/v1/ponds/{id}/maintenance", assigned.getId()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].type").value("FILTER_CLEANING"))
                .andExpect(jsonPath("$[1].notes").value("Cambio parcial"));
        edgeConfig().andExpect(jsonPath("$.ponds[0].lastCareAt").value("2026-01-16T08:00:00Z"));
    }

    @Test
    @DisplayName("Invalid maintenance data and ponds of others are rejected")
    void maintenanceIsValidated() throws Exception {
        maintain(operatorJwt, unassigned, "{\"type\":\"OTHER\"}").andExpect(status().isForbidden());
        as(operatorJwt, get("/api/v1/ponds/{id}/maintenance", unassigned.getId()))
                .andExpect(status().isForbidden());
        maintain(operatorJwt, assigned, "{\"type\":\"PAINT\"}").andExpect(status().isBadRequest());
        maintain(operatorJwt, assigned, "{}").andExpect(status().isBadRequest());
        maintain(operatorJwt, assigned, "{\"type\":\"OTHER\",\"performedAt\":\""
                + Instant.now().plusSeconds(3600) + "\"}").andExpect(status().isBadRequest());
        as(adminJwt, get("/api/v1/ponds/{id}/maintenance", 999999)).andExpect(status().isNotFound());
        assertEquals(0, maintenanceRepository.count());
    }

    @Test
    @DisplayName("A pH risk warns the operator and the owner once while it lasts")
    void preventiveRiskWarnsOnce() throws Exception {
        Instant start = Instant.now().minusSeconds(600).truncatedTo(ChronoUnit.SECONDS);

        forecast("safe-1", start, false);
        assertEquals(0, notificationRepository.count());

        forecast("risk-1", start.plusSeconds(60), true);
        forecast("risk-1", start.plusSeconds(60), true);
        forecast("risk-2", start.plusSeconds(120), true);

        List<NotificationEntity> sent = notificationRepository.findAll();
        assertEquals(2, sent.size());
        assertTrue(sent.stream().allMatch(n -> "PREVENTIVE_PH".equals(n.getCategory())));
        assertTrue(sent.stream().anyMatch(n -> n.getRecipientUserId().equals(operator.getId())));
        assertTrue(sent.stream().anyMatch(n -> n.getRecipientUserId().equals(admin.getId())));
        assertTrue(sent.get(0).getMessage().contains("Estanque Norte"));
        as(operatorJwt, get("/api/v1/users/{id}/notifications", operator.getId()))
                .andExpect(jsonPath("$[0].category").value("PREVENTIVE_PH"))
                .andExpect(jsonPath("$[0].type").value("WARNING"))
                .andExpect(jsonPath("$[0].pondId").value(assigned.getId()));

        // Quiet for longer than the quiet period: the next one is a new risk.
        forecast("risk-3", start.plusSeconds(360), true);
        assertEquals(4, notificationRepository.count());

        // A maintenance closes the risk, so a later one is announced again.
        maintain(operatorJwt, assigned, "{\"type\":\"WATER_CHANGE\",\"performedAt\":\""
                + start.plusSeconds(390) + "\"}").andExpect(status().isCreated());
        forecast("risk-4", start.plusSeconds(420), true);
        assertEquals(6, notificationRepository.count());
    }

    @Test
    @DisplayName("An old forecast is stored without warning anyone")
    void oldForecastsDoNotWarn() throws Exception {
        forecast("old-1", Instant.now().minusSeconds(3600), true);
        assertEquals(1, forecastRepository.count());
        assertEquals(0, notificationRepository.count());
    }
}
