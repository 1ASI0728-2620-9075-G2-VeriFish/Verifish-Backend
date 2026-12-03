package io.github.rafaviv.yakubackend.equipment.interfaces.rest;

import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Equipment;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Farm;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Pond;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.EquipmentType;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.Species;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.EquipmentRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.FarmRepository;
import io.github.rafaviv.yakubackend.equipment.infrastructure.persistence.jpa.repositories.PondRepository;
import io.github.rafaviv.yakubackend.iam.domain.model.aggregates.User;
import io.github.rafaviv.yakubackend.iam.domain.model.entities.Role;
import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.Email;
import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.HashedPassword;
import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.Roles;
import io.github.rafaviv.yakubackend.iam.infrastructure.persistence.jpa.repositories.RoleRepository;
import io.github.rafaviv.yakubackend.iam.infrastructure.persistence.jpa.repositories.UserRepository;
import io.github.rafaviv.yakubackend.iam.infrastructure.tokens.jwt.BearerTokenService;
import io.github.rafaviv.yakubackend.telemetry.application.internal.ReadingSignatureValidator;
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.FarmThresholdRepository;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:farmaccess;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false;MODE=PostgreSQL;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mqtt.MqttAutoConfiguration,org.springframework.boot.autoconfigure.integration.IntegrationAutoConfiguration",
        "spring.sql.init.mode=never",
        "mqtt.enabled=false"
})
class FarmAccessIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private FarmRepository farmRepository;
    @Autowired private PondRepository pondRepository;
    @Autowired private EquipmentRepository equipmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private BearerTokenService tokenService;
    @Autowired private FarmThresholdRepository farmThresholdRepository;

    private Farm farm;
    private Farm otherFarm;
    private Pond assigned;
    private Pond unassigned;
    private Equipment assignedPump;
    private Equipment unassignedPump;
    private User operator;
    private String adminJwt;
    private String otherAdminJwt;
    private String operatorJwt;

    @BeforeEach
    void setUp() {
        farmThresholdRepository.deleteAll();
        equipmentRepository.deleteAll();
        pondRepository.deleteAll();
        farmRepository.deleteAll();
        userRepository.deleteAll();

        User admin = user("access_admin", Roles.ADMIN);
        User otherAdmin = user("access_other", Roles.ADMIN);
        operator = user("access_operator", Roles.OPERATOR);
        farm = farmRepository.save(new Farm("Granja A", admin.getId(), "Lima"));
        otherFarm = farmRepository.save(new Farm("Granja B", otherAdmin.getId(), "Cusco"));

        assigned = new Pond(farm.getId(), "Asignado", Species.TRUCHA, 500.0);
        assigned.assignOperator(operator.getId());
        assigned = pondRepository.save(assigned);
        unassigned = pondRepository.save(new Pond(farm.getId(), "Sin asignar", Species.TRUCHA, 500.0));
        assignedPump = pump("ACC-1-B1", assigned);
        unassignedPump = pump("ACC-2-B1", unassigned);

        adminJwt = tokenService.generateToken(admin.getId(), "ADMIN", farm.getId());
        otherAdminJwt = tokenService.generateToken(otherAdmin.getId(), "ADMIN", otherFarm.getId());
        operatorJwt = tokenService.generateToken(operator.getId(), "OPERATOR", farm.getId());
    }

    private User user(String name, Roles role) {
        Role saved = roleRepository.findByName(role).orElseGet(() -> roleRepository.save(new Role(role)));
        User user = new User(name, new Email(name + "@yaku.com"), new HashedPassword("hashedPassword123"),
                "Nombre", "Prueba", true);
        user.addRole(saved);
        return userRepository.save(user);
    }

    private Equipment pump(String code, Pond pond) {
        Equipment equipment = new Equipment(EquipmentType.ACTUATOR, code, code, farm.getId());
        equipment.linkToPond(pond.getId());
        return equipmentRepository.save(equipment);
    }

    private ResultActions as(String jwt, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt));
    }

    @Test
    @DisplayName("An operator only sees and controls the ponds assigned to them")
    void operatorIsLimitedToAssignedPonds() throws Exception {
        as(operatorJwt, get("/api/v1/ponds"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(assigned.getId()));
        as(operatorJwt, get("/api/v1/equipment"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(assignedPump.getId()));

        as(operatorJwt, get("/api/v1/ponds/{id}", unassigned.getId())).andExpect(status().isForbidden());
        as(operatorJwt, get("/api/v1/ponds/{id}/forecast", unassigned.getId())).andExpect(status().isForbidden());
        as(operatorJwt, get("/api/v1/ponds/{id}/commands", unassigned.getId())).andExpect(status().isForbidden());
        as(operatorJwt, get("/api/v1/telemetry/ponds/{id}/status", unassigned.getId()))
                .andExpect(status().isForbidden());
        as(operatorJwt, post("/api/v1/equipment/{id}/command", unassignedPump.getId()))
                .andExpect(status().isForbidden());

        as(operatorJwt, get("/api/v1/ponds/{id}/forecast", assigned.getId())).andExpect(status().isOk());
        as(operatorJwt, post("/api/v1/equipment/{id}/command", assignedPump.getId())).andExpect(status().isOk());
        as(adminJwt, get("/api/v1/ponds")).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @DisplayName("Thresholds belong to a farm and only its administrator changes them")
    void thresholdsArePerFarm() throws Exception {
        String payload = "{\"species\":\"TRUCHA\",\"minTemperature\":11,\"maxTemperature\":17,"
                + "\"minTurbidity\":0,\"maxTurbidity\":20,\"minPh\":6.8,\"maxPh\":7.8,\"ica\":50}";

        as(operatorJwt, post("/api/v1/telemetry/thresholds")
                .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isForbidden());
        as(adminJwt, post("/api/v1/telemetry/thresholds")
                .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated());

        as(adminJwt, get("/api/v1/telemetry/thresholds/TRUCHA"))
                .andExpect(jsonPath("$.maxTurbidity").value(20.0))
                .andExpect(jsonPath("$.minPh").value(6.8));
        as(operatorJwt, get("/api/v1/telemetry/thresholds/TRUCHA"))
                .andExpect(jsonPath("$.maxTemperature").value(17.0));
        as(otherAdminJwt, get("/api/v1/telemetry/thresholds/TRUCHA"))
                .andExpect(jsonPath("$.maxTurbidity").value(25.0))
                .andExpect(jsonPath("$.minPh").value(6.5));

        as(adminJwt, post("/api/v1/telemetry/thresholds").contentType(MediaType.APPLICATION_JSON)
                .content("{\"species\":\"TRUCHA\",\"minTemperature\":19,\"maxTemperature\":12}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("The administrator sees when the farm Edge last connected")
    void edgeStatusShowsLastContact() throws Exception {
        String url = "/api/v1/farms/" + farm.getId() + "/edge-status";
        as(adminJwt, get(url)).andExpect(jsonPath("$.connected").value(false));

        long timestamp = Instant.now().getEpochSecond();
        String path = "/api/v1/edge/config";
        mockMvc.perform(get(path)
                        .header("X-Farm-Id", farm.getId())
                        .header("X-Timestamp", timestamp)
                        .header("X-Signature", ReadingSignatureValidator.computeHmacSha256Hex(
                                farm.getFarmToken(), "GET\n" + path + "\n" + timestamp)))
                .andExpect(status().isOk());

        as(adminJwt, get(url))
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.lastSeenAt").isNotEmpty());
        as(operatorJwt, get(url)).andExpect(status().isForbidden());
        as(otherAdminJwt, get(url)).andExpect(status().isForbidden());
    }
}
