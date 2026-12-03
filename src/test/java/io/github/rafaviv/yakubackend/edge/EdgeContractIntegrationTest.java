package io.github.rafaviv.yakubackend.edge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.rafaviv.yakubackend.edge.domain.model.aggregates.DeviceCommand;
import io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories.DeviceCommandRepository;
import io.github.rafaviv.yakubackend.edge.infrastructure.persistence.jpa.repositories.PhForecastRepository;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Farm;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Pond;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.EquipmentType;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.Species;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.EquipmentRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.FarmRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.PondRepository;
import io.github.rafaviv.yakubackend.iam.infrastructure.tokens.jwt.BearerTokenService;
import io.github.rafaviv.yakubackend.iam.domain.model.aggregates.User;
import io.github.rafaviv.yakubackend.iam.domain.model.entities.Role;
import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.Email;
import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.HashedPassword;
import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.Roles;
import io.github.rafaviv.yakubackend.iam.infrastructure.persistence.jpa.repositories.RoleRepository;
import io.github.rafaviv.yakubackend.iam.infrastructure.persistence.jpa.repositories.UserRepository;
import io.github.rafaviv.yakubackend.telemetry.application.internal.ReadingSignatureValidator;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.SensorReadingRepository;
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

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:edgecontract;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false;MODE=PostgreSQL;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mqtt.MqttAutoConfiguration,org.springframework.boot.autoconfigure.integration.IntegrationAutoConfiguration",
        "spring.sql.init.mode=never",
        "mqtt.enabled=false"
})
class EdgeContractIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private FarmRepository farmRepository;
    @Autowired private PondRepository pondRepository;
    @Autowired private EquipmentRepository equipmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private BearerTokenService tokenService;
    @Autowired private SensorReadingRepository readingRepository;
    @Autowired private DeviceCommandRepository commandRepository;
    @Autowired private PhForecastRepository forecastRepository;

    private Farm farm;
    private Farm otherFarm;
    private Pond pond;
    private Equipment pump;
    private String jwt;

    @BeforeEach
    void setUp() {
        commandRepository.deleteAll();
        forecastRepository.deleteAll();
        readingRepository.deleteAll();
        equipmentRepository.deleteAll();
        pondRepository.deleteAll();
        farmRepository.deleteAll();
        userRepository.deleteAll();

        Role adminRole = roleRepository.findByName(Roles.ADMIN)
                .orElseGet(() -> roleRepository.save(new Role(Roles.ADMIN)));
        User admin = new User("edge_admin", new Email("edge_admin@yaku.com"),
                new HashedPassword("hashedPassword123"), "Admin", "Edge", true);
        admin.addRole(adminRole);
        admin = userRepository.save(admin);

        farm = farmRepository.save(new Farm("Granja Edge", admin.getId(), "Lima"));
        otherFarm = farmRepository.save(new Farm("Otra Granja", admin.getId() + 1000, "Cusco"));
        pond = pondRepository.save(new Pond(farm.getId(), "Estanque 1", Species.TRUCHA, 500.0));

        pump = linked(EquipmentType.ACTUATOR, "YAKU-001-B1");
        linked(EquipmentType.SENSOR, "YAKU-001-TEMP");
        jwt = tokenService.generateToken(admin.getId(), "ADMIN", farm.getId());
    }

    private Equipment linked(EquipmentType type, String code) {
        Equipment equipment = new Equipment(type, code, code, farm.getId());
        equipment.linkToPond(pond.getId());
        return equipmentRepository.save(equipment);
    }

    private ResultActions edgeGet(Farm signer, String path, long timestamp) throws Exception {
        String signature = ReadingSignatureValidator.computeHmacSha256Hex(
                signer.getFarmToken(), "GET\n" + path + "\n" + timestamp);
        return mockMvc.perform(get(path)
                .header("X-Farm-Id", signer.getId())
                .header("X-Timestamp", timestamp)
                .header("X-Signature", signature));
    }

    private ResultActions edgePost(Farm signer, String path, String body) throws Exception {
        return mockMvc.perform(post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Farm-Id", signer.getId())
                .header("X-Signature", ReadingSignatureValidator.computeHmacSha256Hex(signer.getFarmToken(), body))
                .content(body));
    }

    private long now() {
        return Instant.now().getEpochSecond();
    }

    private String queueCommand() throws Exception {
        String response = mockMvc.perform(post("/api/v1/equipment/{id}/command", pump.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        JsonNode node = objectMapper.readTree(response);
        return node.get("commandId").asText();
    }

    @Test
    @DisplayName("The signed configuration lists the ponds with their devices and thresholds")
    void configListsPondsDevicesAndThresholds() throws Exception {
        edgeGet(farm, "/api/v1/edge/config", now())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.farmId").value(farm.getId()))
                .andExpect(jsonPath("$.configVersion").isNotEmpty())
                .andExpect(jsonPath("$.ponds[0].pondId").value(pond.getId()))
                .andExpect(jsonPath("$.ponds[0].species").value("TRUCHA"))
                .andExpect(jsonPath("$.ponds[0].deviceIds.length()").value(1))
                .andExpect(jsonPath("$.ponds[0].deviceIds[0]").value("YAKU-001"))
                .andExpect(jsonPath("$.ponds[0].thresholds.minPh").isNumber())
                .andExpect(jsonPath("$.ponds[0].thresholds.minIca").isNumber());
    }

    @Test
    @DisplayName("Reads without signature, with an old timestamp or with an unknown farm are rejected with 401")
    void unsignedOrStaleReadsAreRejected() throws Exception {
        mockMvc.perform(get("/api/v1/edge/config")).andExpect(status().isUnauthorized());
        edgeGet(farm, "/api/v1/edge/config", now() - 3600).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/edge/commands")
                        .header("X-Farm-Id", 999999)
                        .header("X-Timestamp", now())
                        .header("X-Signature", "0".repeat(64)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Ingest keeps measuredAt and rejects devices of another farm with 404")
    void ingestKeepsMeasuredAtAndChecksTheFarm() throws Exception {
        String body = "{\"deviceId\":\"YAKU-001\",\"measuredAt\":\"2026-01-15T10:20:30Z\",\"ph\":7.1}";

        edgePost(farm, "/api/v1/telemetry/manual-ingest", body).andExpect(status().isOk());
        var readings = readingRepository.findByPondIdOrderByTimestampDesc(pond.getId());
        assertEquals(1, readings.size());
        assertEquals(LocalDateTime.of(2026, 1, 15, 10, 20, 30), readings.get(0).getTimestamp());

        edgePost(otherFarm, "/api/v1/telemetry/manual-ingest", body).andExpect(status().isNotFound());
        edgePost(farm, "/api/v1/telemetry/manual-ingest", "{\"ph\":7.1}").andExpect(status().isBadRequest());
        edgePost(farm, "/api/v1/telemetry/manual-ingest", "{\"deviceId\":\"YAKU-001\"}")
                .andExpect(status().isBadRequest());
        edgePost(farm, "/api/v1/telemetry/manual-ingest",
                "{\"deviceId\":\"YAKU-001\",\"measuredAt\":\"ayer\",\"ph\":7.1}")
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("An order is queued once, delivered to its farm and confirmed by the Edge")
    void commandLifecycle() throws Exception {
        String commandId = queueCommand();
        assertEquals(commandId, queueCommand());

        edgeGet(farm, "/api/v1/edge/commands", now())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.commands.length()").value(1))
                .andExpect(jsonPath("$.commands[0].commandId").value(commandId))
                .andExpect(jsonPath("$.commands[0].deviceId").value("YAKU-001"))
                .andExpect(jsonPath("$.commands[0].command").value("PUMP1_ON"))
                .andExpect(jsonPath("$.commands[0].expiresAt").isNotEmpty());
        edgeGet(otherFarm, "/api/v1/edge/commands", now())
                .andExpect(jsonPath("$.commands.length()").value(0));

        String ackPath = "/api/v1/edge/commands/" + commandId + "/ack";
        String executed = "{\"status\":\"EXECUTED\",\"executedAt\":\"2026-01-15T10:20:30Z\"}";
        edgePost(otherFarm, ackPath, executed).andExpect(status().isNotFound());
        edgePost(farm, ackPath, "{\"status\":\"DONE\"}").andExpect(status().isBadRequest());
        edgePost(farm, ackPath, executed)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXECUTED"));
        edgePost(farm, ackPath, "{\"status\":\"FAILED\"}")
                .andExpect(jsonPath("$.status").value("EXECUTED"));

        edgeGet(farm, "/api/v1/edge/commands", now())
                .andExpect(jsonPath("$.commands.length()").value(0));
        mockMvc.perform(get("/api/v1/ponds/{id}/commands", pond.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].commandId").value(commandId))
                .andExpect(jsonPath("$[0].status").value("EXECUTED"));
    }

    @Test
    @DisplayName("An overdue order expires and is no longer delivered")
    void overdueCommandsExpire() throws Exception {
        commandRepository.save(new DeviceCommand(farm.getId(), pond.getId(), pump.getId(), "YAKU-001",
                "PUMP1_ON", Instant.now().minusSeconds(600), 120));

        edgeGet(farm, "/api/v1/edge/commands", now())
                .andExpect(jsonPath("$.commands.length()").value(0));
        mockMvc.perform(get("/api/v1/ponds/{id}/commands", pond.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(jsonPath("$[0].status").value("EXPIRED"));
    }

    @Test
    @DisplayName("Forecasts are stored once and the latest one is shown for the pond")
    void forecasts() throws Exception {
        String path = "/api/v1/ponds/" + pond.getId() + "/forecast";
        mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(jsonPath("$.status").value("NO_DATA"));

        String body = "{\"forecastId\":\"f-1\",\"pondId\":" + pond.getId()
                + ",\"deviceId\":\"YAKU-001\",\"measuredAt\":\"2026-01-15T10:20:30Z\",\"observedPh\":7.6,"
                + "\"predictedPh\":8.1,\"targetAt\":\"2026-01-15T10:23:30Z\",\"limit\":8.0,\"limitType\":\"MAX\","
                + "\"preventive\":true,\"modelVersion\":\"ph-lr-1\"}";
        edgePost(farm, "/api/v1/edge/forecasts", body).andExpect(status().isCreated());
        edgePost(farm, "/api/v1/edge/forecasts", body).andExpect(status().isOk());
        edgePost(otherFarm, "/api/v1/edge/forecasts", body).andExpect(status().isNotFound());
        edgePost(farm, "/api/v1/edge/forecasts", "{\"forecastId\":\"f-2\"}").andExpect(status().isBadRequest());
        assertEquals(1, forecastRepository.count());

        mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.predictedPh").value(8.1))
                .andExpect(jsonPath("$.limit").value(8.0))
                .andExpect(jsonPath("$.preventive").value(true));
    }

    @Test
    @DisplayName("A physical code cannot be registered twice")
    void duplicatePhysicalCodeIsRejected() throws Exception {
        String payload = "{\"type\":\"SENSOR\",\"name\":\"Repetido\",\"physicalCode\":\"YAKU-001-TEMP\",\"farmId\":"
                + farm.getId() + "}";
        mockMvc.perform(post("/api/v1/equipment")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isConflict());
    }
}
