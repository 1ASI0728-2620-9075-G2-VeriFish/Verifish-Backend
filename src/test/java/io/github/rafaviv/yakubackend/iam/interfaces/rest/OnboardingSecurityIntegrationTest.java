package io.github.rafaviv.yakubackend.iam.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Farm;
import io.github.rafaviv.yakubackend.equipment.domain.model.aggregates.Pond;
import io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects.Species;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:onboardingdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false;MODE=PostgreSQL;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mqtt.MqttAutoConfiguration,org.springframework.boot.autoconfigure.integration.IntegrationAutoConfiguration",
        "spring.sql.init.mode=never",
        "mqtt.enabled=false"
})
class OnboardingSecurityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private FarmRepository farmRepository;
    @Autowired private PondRepository pondRepository;
    @Autowired private BearerTokenService tokenService;

    private User adminA;
    private User adminB;
    private User operatorA;
    private User operatorB;
    private Farm farmA;
    private Farm farmB;

    @BeforeEach
    void setUp() {
        pondRepository.deleteAll();
        farmRepository.deleteAll();
        userRepository.deleteAll();

        adminA = saveUser("admin_a", Roles.ADMIN, null);
        adminB = saveUser("admin_b", Roles.ADMIN, null);
        farmA = farmRepository.save(new Farm("Farm A", adminA.getId(), "Huanta"));
        farmB = farmRepository.save(new Farm("Farm B", adminB.getId(), "Jauja"));
        operatorA = saveUser("operator_a", Roles.OPERATOR, farmA.getId());
        operatorB = saveUser("operator_b", Roles.OPERATOR, farmB.getId());
    }

    @Test
    @DisplayName("An administrator only lists the users of their own farm")
    void listUsers_ReturnsOnlyOwnFarm() throws Exception {
        mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, bearer(adminA, farmA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(operatorA.getId()));
        mockMvc.perform(get("/api/v1/users").param("farmId", farmB.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminA, farmA)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A user cannot read accounts of another farm")
    void getUser_OfAnotherFarm_Returns403() throws Exception {
        mockMvc.perform(get("/api/v1/users/{id}", operatorB.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminA, farmA)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/users/{id}", adminA.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminA, farmA)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Sign-up ignores a farm ID sent by the client")
    void signUp_IgnoresRequestedFarm() throws Exception {
        String body = """
                {"username":"intruder","email":"intruder@verifish.test","password":"Password123",
                 "firstName":"New","lastName":"Admin","role":"ADMIN","farmId":%d}
                """.formatted(farmA.getId());
        mockMvc.perform(post("/api/v1/users/signup").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        assertNull(userRepository.findByUsername("intruder").orElseThrow().getFarmId());
    }

    @Test
    @DisplayName("After creating a farm, the refreshed token includes it and a second farm is rejected")
    void createFarm_ThenRefresh_AndOnlyOneFarm() throws Exception {
        User admin = saveUser("admin_new", Roles.ADMIN, null);
        String withoutFarm = "Bearer " + tokenService.generateToken(admin.getId(), "ADMIN", null);
        String body = "{\"name\":\"New Farm\",\"address\":\"Lima\"}";

        mockMvc.perform(post("/api/v1/farms").header(HttpHeaders.AUTHORIZATION, withoutFarm)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        String response = mockMvc.perform(post("/api/v1/users/refresh").header(HttpHeaders.AUTHORIZATION, withoutFarm))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Long farmId = farmRepository.findByOwnerId(admin.getId()).get(0).getId();
        assertEquals(farmId, tokenService.getFarmIdFromToken(objectMapper.readTree(response).get("token").asText()));
        mockMvc.perform(post("/api/v1/farms").header(HttpHeaders.AUTHORIZATION, withoutFarm)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("An administrator cannot read another farm key or create invitations for it")
    void otherFarm_KeyAndInvitations_Return403() throws Exception {
        mockMvc.perform(get("/api/v1/farms/{id}", farmB.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminA, farmA)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/iam/farms/{farmId}/tokens", farmB.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminA, farmA)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/iam/farms/{farmId}/tokens", farmA.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminA, farmA)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Only operators of the farm can be assigned to its ponds")
    void assignOperator_MustBelongToFarm() throws Exception {
        Pond pond = pondRepository.save(new Pond(farmA.getId(), "Pond A", Species.TRUCHA, 100.0));

        mockMvc.perform(post("/api/v1/ponds/{id}/assignments", pond.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminA, farmA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"operatorId\":" + operatorB.getId() + "}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/ponds/{id}/assignments", pond.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminA, farmA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"operatorId\":" + operatorA.getId() + "}"))
                .andExpect(status().isOk());
    }

    private User saveUser(String username, Roles roleName, Long farmId) {
        Role role = roleRepository.findByName(roleName)
                .orElseGet(() -> roleRepository.save(new Role(roleName)));
        User user = new User(username, new Email(username + "@verifish.test"),
                new HashedPassword("hashedPassword123"), "Test", "User", true);
        user.addRole(role);
        user.setFarmId(farmId);
        return userRepository.save(user);
    }

    private String bearer(User user, Farm farm) {
        return "Bearer " + tokenService.generateToken(user.getId(), "ADMIN", farm.getId());
    }
}
