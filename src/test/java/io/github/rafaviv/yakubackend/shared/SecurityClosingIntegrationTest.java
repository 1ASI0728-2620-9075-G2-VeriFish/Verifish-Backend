package io.github.rafaviv.yakubackend.shared;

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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:securityclosing;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false;MODE=PostgreSQL;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mqtt.MqttAutoConfiguration,org.springframework.boot.autoconfigure.integration.IntegrationAutoConfiguration",
        "spring.sql.init.mode=never",
        "mqtt.enabled=false",
        "notification.webhook.secret=test-secret"
})
class SecurityClosingIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private BearerTokenService tokenService;

    private User alice;
    private User bob;
    private String aliceJwt;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        alice = user("sec_alice");
        bob = user("sec_bob");
        aliceJwt = tokenService.generateToken(alice.getId(), "ADMIN", 1L);
    }

    private User user(String name) {
        Role role = roleRepository.findByName(Roles.ADMIN).orElseGet(() -> roleRepository.save(new Role(Roles.ADMIN)));
        User u = new User(name, new Email(name + "@yaku.com"), new HashedPassword("hashedPassword123"),
                "Nombre", "Prueba", true);
        u.addRole(role);
        return userRepository.save(u);
    }

    private String bearer() {
        return "Bearer " + aliceJwt;
    }

    @Test
    @DisplayName("Device token: only the owner can register it")
    void deviceTokenOnlyOwner() throws Exception {
        String body = "{\"fcmToken\":\"fcm-token-1\"}";
        mockMvc.perform(post("/api/v1/users/{id}/device-tokens", bob.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/users/{id}/device-tokens", alice.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Subscriptions: another user's subscription cannot be read, changed or cancelled")
    void subscriptionsOnlyOwner() throws Exception {
        mockMvc.perform(get("/api/v1/subscriptions/{id}", bob.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/subscriptions/{id}", bob.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"planId\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/subscriptions/{id}", bob.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/subscriptions/{id}/checkout", bob.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"planId\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Notification webhook: requires the secret when one is configured")
    void webhookRequiresSecret() throws Exception {
        String payload = "{\"type\":\"CRITICAL\",\"message\":\"Fallo\",\"userId\":" + alice.getId()
                + ",\"value\":35.0,\"sensorType\":\"TEMPERATURE\",\"hardwareStatus\":\"OFFLINE\"}";
        mockMvc.perform(post("/api/v1/webhooks/notifications")
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/webhooks/notifications")
                        .header("X-Webhook-Secret", "wrong")
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/webhooks/notifications")
                        .header("X-Webhook-Secret", "test-secret")
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated());
    }
}
