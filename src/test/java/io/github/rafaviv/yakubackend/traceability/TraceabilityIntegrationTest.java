package io.github.rafaviv.yakubackend.traceability;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Farm;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Pond;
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
import io.github.rafaviv.yakubackend.telemetry.domain.model.aggregates.SensorReading;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.MeasurementValue;
import io.github.rafaviv.yakubackend.telemetry.domain.model.valueobjects.SensorType;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.SensorReadingRepository;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.BatchRepository;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.TraceCertificateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:traceability;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false;MODE=PostgreSQL;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mqtt.MqttAutoConfiguration,org.springframework.boot.autoconfigure.integration.IntegrationAutoConfiguration",
        "spring.sql.init.mode=never",
        "mqtt.enabled=false"
})
class TraceabilityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private FarmRepository farmRepository;
    @Autowired private PondRepository pondRepository;
    @Autowired private EquipmentRepository equipmentRepository;
    @Autowired private MaintenanceRepository maintenanceRepository;
    @Autowired private SensorReadingRepository readingRepository;
    @Autowired private BatchRepository batchRepository;
    @Autowired private TraceCertificateRepository certificateRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private BearerTokenService tokenService;

    private Farm farm;
    private Pond pond;
    private String adminJwt;
    private String operatorJwt;
    private String otherAdminJwt;

    @BeforeEach
    void setUp() {
        certificateRepository.deleteAll();
        batchRepository.deleteAll();
        readingRepository.deleteAll();
        maintenanceRepository.deleteAll();
        equipmentRepository.deleteAll();
        pondRepository.deleteAll();
        farmRepository.deleteAll();
        userRepository.deleteAll();

        User admin = user("trace_admin", Roles.ADMIN);
        User operator = user("trace_operator", Roles.OPERATOR);
        User otherAdmin = user("trace_other", Roles.ADMIN);
        farm = farmRepository.save(new Farm("Granja Trazable", admin.getId(), "Lima"));
        Farm otherFarm = farmRepository.save(new Farm("Granja Ajena", otherAdmin.getId(), "Cusco"));
        pond = pondRepository.save(new Pond(farm.getId(), "Estanque Norte", Species.TRUCHA, 500.0));

        adminJwt = tokenService.generateToken(admin.getId(), "ADMIN", farm.getId());
        operatorJwt = tokenService.generateToken(operator.getId(), "OPERATOR", farm.getId());
        otherAdminJwt = tokenService.generateToken(otherAdmin.getId(), "ADMIN", otherFarm.getId());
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

    private ResultActions postAs(String jwt, String path, String body) throws Exception {
        return as(jwt, post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long createBatch() throws Exception {
        Instant sowing = Instant.now().minus(3, ChronoUnit.DAYS);
        String response = postAs(adminJwt, "/api/v1/batches",
                "{\"pondId\":" + pond.getId() + ",\"sowingDate\":\"" + sowing + "\",\"initialQuantity\":1000}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(response.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private void reading(SensorType type, double value, int hoursAgo) {
        readingRepository.save(new SensorReading(pond.getId(), type, new MeasurementValue(value, "u"),
                LocalDateTime.now().minusHours(hoursAgo)));
    }

    private void harvest(long batchId) throws Exception {
        postAs(adminJwt, "/api/v1/batches/" + batchId + "/harvest",
                "{\"biomassKg\":420.5,\"accumulatedMortality\":35,\"harvestTemperature\":13.2}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HARVESTED"));
    }

    @Test
    @DisplayName("Only the administrator registers a batch, and only one can be active in a pond")
    void batchRulesAreEnforced() throws Exception {
        String body = "{\"pondId\":" + pond.getId() + ",\"initialQuantity\":1000}";
        postAs(operatorJwt, "/api/v1/batches", body).andExpect(status().isForbidden());
        postAs(otherAdminJwt, "/api/v1/batches", body).andExpect(status().isForbidden());
        postAs(adminJwt, "/api/v1/batches", "{\"pondId\":999999,\"initialQuantity\":10}")
                .andExpect(status().isNotFound());
        postAs(adminJwt, "/api/v1/batches", "{\"pondId\":" + pond.getId() + ",\"initialQuantity\":0}")
                .andExpect(status().isBadRequest());
        postAs(adminJwt, "/api/v1/batches", "{\"pondId\":" + pond.getId() + ",\"initialQuantity\":10,"
                + "\"sowingDate\":\"" + Instant.now().plus(2, ChronoUnit.DAYS) + "\"}")
                .andExpect(status().isBadRequest());

        postAs(adminJwt, "/api/v1/batches", body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.species").value("TRUCHA"))
                .andExpect(jsonPath("$.pondName").value("Estanque Norte"));
        postAs(adminJwt, "/api/v1/batches", body).andExpect(status().isConflict());
        assertEquals(1, batchRepository.count());
    }

    @Test
    @DisplayName("A harvest needs valid data and a certificate needs a harvested batch")
    void harvestAndCertificateRules() throws Exception {
        long batchId = createBatch();
        postAs(adminJwt, "/api/v1/batches/" + batchId + "/certificate", "{}").andExpect(status().isConflict());

        postAs(adminJwt, "/api/v1/batches/" + batchId + "/harvest", "{\"biomassKg\":420.5}")
                .andExpect(status().isBadRequest());
        postAs(adminJwt, "/api/v1/batches/" + batchId + "/harvest",
                "{\"biomassKg\":420.5,\"accumulatedMortality\":5000,\"harvestTemperature\":13}")
                .andExpect(status().isBadRequest());
        postAs(adminJwt, "/api/v1/batches/" + batchId + "/harvest",
                "{\"harvestedAt\":\"" + Instant.now().minus(10, ChronoUnit.DAYS)
                        + "\",\"biomassKg\":420.5,\"accumulatedMortality\":5,\"harvestTemperature\":13}")
                .andExpect(status().isBadRequest());

        harvest(batchId);
        postAs(adminJwt, "/api/v1/batches/" + batchId + "/harvest",
                "{\"biomassKg\":1,\"accumulatedMortality\":1,\"harvestTemperature\":10}")
                .andExpect(status().isConflict());
        as(otherAdminJwt, get("/api/v1/batches/{id}", batchId)).andExpect(status().isForbidden());
        as(adminJwt, get("/api/v1/batches/{id}", batchId)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("The certificate is issued once, shown without a session and detects altered content")
    void certificateIsIssuedAndVerified() throws Exception {
        long batchId = createBatch();
        reading(SensorType.PH, 7.0, 40);
        reading(SensorType.PH, 7.4, 30);
        reading(SensorType.TEMPERATURE, 12.0, 30);
        harvest(batchId);

        String response = postAs(adminJwt, "/api/v1/batches/" + batchId + "/certificate", "{}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.anchorStatus").value("PENDING"))
                .andExpect(jsonPath("$.contentHash").isString())
                .andReturn().getResponse().getContentAsString();
        String code = response.replaceAll(".*\"publicCode\":\"([^\"]+)\".*", "$1");
        String hash = response.replaceAll(".*\"contentHash\":\"([^\"]+)\".*", "$1");
        assertEquals(64, hash.length());
        assertFalse(code.contains("{"));

        postAs(adminJwt, "/api/v1/batches/" + batchId + "/certificate", "{}").andExpect(status().isConflict());
        as(adminJwt, get("/api/v1/batches/{id}", batchId))
                .andExpect(jsonPath("$.status").value("CERTIFIED"))
                .andExpect(jsonPath("$.certificatePublicCode").value(code));
        as(adminJwt, get("/api/v1/certificates")).andExpect(jsonPath("$.length()").value(1));
        as(otherAdminJwt, get("/api/v1/certificates")).andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/api/v1/public/verify/{code}", code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_ANCHOR"))
                .andExpect(jsonPath("$.integrityOk").value(true))
                .andExpect(jsonPath("$.contentHash").value(hash))
                .andExpect(jsonPath("$.content.batch.species").value("TRUCHA"))
                .andExpect(jsonPath("$.content.batch.biomassKg").value(420.5))
                .andExpect(jsonPath("$.content.farm.name").value("Granja Trazable"))
                .andExpect(jsonPath("$.content.waterQuality.sensors.PH.average").value(7.2))
                .andExpect(jsonPath("$.content.waterQuality.sensors.PH.samples").value(2))
                .andExpect(jsonPath("$.content.waterQuality.readings").value(3))
                .andExpect(jsonPath("$.content.farmId").doesNotExist());

        jdbcTemplate.update("update trace_certificates set content_json = replace(content_json, 'TRUCHA', 'SALMON')");
        mockMvc.perform(get("/api/v1/public/verify/{code}", code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALTERED"))
                .andExpect(jsonPath("$.integrityOk").value(false));
    }

    @Test
    @DisplayName("An unknown code is not found")
    void unknownCodeIsNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/public/verify/{code}", "does-not-exist"))
                .andExpect(status().isNotFound());
    }
}
