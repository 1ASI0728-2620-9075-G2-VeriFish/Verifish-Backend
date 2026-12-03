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
import io.github.rafaviv.yakubackend.telemetry.infrastructure.persistence.jpa.repositories.SensorReadingRepository;
import io.github.rafaviv.yakubackend.traceability.application.internal.commandservices.AnchorService;
import io.github.rafaviv.yakubackend.traceability.application.internal.outboundservices.AnchorGateway;
import io.github.rafaviv.yakubackend.traceability.domain.model.aggregates.TraceCertificate;
import io.github.rafaviv.yakubackend.traceability.domain.model.valueobjects.AnchorStatus;
import io.github.rafaviv.yakubackend.traceability.domain.services.CanonicalSerializer;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.BatchRepository;
import io.github.rafaviv.yakubackend.traceability.infrastructure.persistence.jpa.repositories.TraceCertificateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:anchoring;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false;MODE=PostgreSQL;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.mqtt.MqttAutoConfiguration,org.springframework.boot.autoconfigure.integration.IntegrationAutoConfiguration",
        "spring.sql.init.mode=never",
        "mqtt.enabled=false",
        "trace.blockchain.max-attempts=2"
})
class AnchoringIntegrationTest {

    /** A blockchain in memory: it remembers the fingerprints and can be told to fail. */
    static class FakeGateway implements AnchorGateway {
        final Set<String> anchored = new HashSet<>();
        boolean failing;
        int sent;

        @Override
        public String network() {
            return "polygon-amoy";
        }

        @Override
        public String contractAddress() {
            return "0x0000000000000000000000000000000000000abc";
        }

        @Override
        public boolean isAnchored(String fingerprintHex) {
            if (failing) {
                throw new IllegalStateException("The blockchain node could not be reached");
            }
            return anchored.contains(fingerprintHex);
        }

        @Override
        public Receipt anchor(String fingerprintHex) {
            if (failing) {
                throw new IllegalStateException("The blockchain node could not be reached");
            }
            anchored.add(fingerprintHex);
            sent++;
            return new Receipt("0xabc123", 4242L);
        }
    }

    @TestConfiguration
    static class FakeBlockchainConfiguration {
        @Bean
        FakeGateway fakeGateway() {
            return new FakeGateway();
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private FakeGateway gateway;
    @Autowired private AnchorService anchorService;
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

    private String adminJwt;
    private String code;
    private Long certificateId;
    private String hash;

    @BeforeEach
    void setUp() throws Exception {
        gateway.anchored.clear();
        gateway.failing = false;
        gateway.sent = 0;
        certificateRepository.deleteAll();
        batchRepository.deleteAll();
        readingRepository.deleteAll();
        maintenanceRepository.deleteAll();
        equipmentRepository.deleteAll();
        pondRepository.deleteAll();
        farmRepository.deleteAll();
        userRepository.deleteAll();

        Role role = roleRepository.findByName(Roles.ADMIN).orElseGet(() -> roleRepository.save(new Role(Roles.ADMIN)));
        User admin = new User("anchor_admin", new Email("anchor_admin@yaku.com"),
                new HashedPassword("hashedPassword123"), "Nombre", "Prueba", true);
        admin.addRole(role);
        admin = userRepository.save(admin);
        Farm farm = farmRepository.save(new Farm("Granja Ancla", admin.getId(), "Lima"));
        Pond pond = pondRepository.save(new Pond(farm.getId(), "Estanque Norte", Species.TRUCHA, 500.0));
        adminJwt = tokenService.generateToken(admin.getId(), "ADMIN", farm.getId());

        String batch = send(post("/api/v1/batches").contentType(MediaType.APPLICATION_JSON)
                .content("{\"pondId\":" + pond.getId() + ",\"initialQuantity\":500,\"sowingDate\":\""
                        + Instant.now().minus(2, ChronoUnit.DAYS) + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long batchId = Long.parseLong(batch.replaceAll(".*\"id\":(\\d+).*", "$1"));
        send(post("/api/v1/batches/" + batchId + "/harvest").contentType(MediaType.APPLICATION_JSON)
                .content("{\"biomassKg\":100,\"accumulatedMortality\":3,\"harvestTemperature\":12}"))
                .andExpect(status().isOk());
        String certificate = send(post("/api/v1/batches/" + batchId + "/certificate"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        code = certificate.replaceAll(".*\"publicCode\":\"([^\"]+)\".*", "$1");
        hash = certificate.replaceAll(".*\"contentHash\":\"([^\"]+)\".*", "$1");
        certificateId = certificateRepository.findByPublicCode(code).orElseThrow().getId();
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt));
    }

    private ResultActions verify() throws Exception {
        return mockMvc.perform(get("/api/v1/public/verify/{code}", code)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("The worker anchors the fingerprint and the public check confirms it in the blockchain")
    void certificateIsAnchoredAndVerified() throws Exception {
        verify().andExpect(jsonPath("$.status").value("PENDING_ANCHOR"))
                .andExpect(jsonPath("$.anchor.status").value("PENDING"));

        assertEquals(1, anchorService.processDue());
        assertEquals(1, gateway.sent);
        assertEquals(0, anchorService.processDue());

        verify().andExpect(jsonPath("$.status").value("VERIFIED"))
                .andExpect(jsonPath("$.integrityOk").value(true))
                .andExpect(jsonPath("$.anchor.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.anchor.network").value("polygon-amoy"))
                .andExpect(jsonPath("$.anchor.txHash").value("0xabc123"))
                .andExpect(jsonPath("$.anchor.blockNumber").value(4242))
                .andExpect(jsonPath("$.anchor.explorerUrl").value(org.hamcrest.Matchers.endsWith("/tx/0xabc123")));
    }

    @Test
    @DisplayName("A rewritten certificate is detected, even if its stored fingerprint was rewritten too")
    void tamperingIsDetected() throws Exception {
        anchorService.processDue();

        jdbcTemplate.update("update trace_certificates set content_json = replace(content_json, 'TRUCHA', 'SALMON')");
        verify().andExpect(jsonPath("$.status").value("ALTERED")).andExpect(jsonPath("$.integrityOk").value(false));

        String rewritten = certificateRepository.findById(certificateId).orElseThrow().getContentJson();
        jdbcTemplate.update("update trace_certificates set content_hash = ?",
                CanonicalSerializer.sha256Hex(rewritten));
        verify().andExpect(jsonPath("$.status").value("NOT_ON_CHAIN")).andExpect(jsonPath("$.integrityOk").value(true));
    }

    @Test
    @DisplayName("When the blockchain cannot be consulted the check does not claim a verification")
    void unavailableChainIsReported() throws Exception {
        anchorService.processDue();
        gateway.failing = true;
        verify().andExpect(jsonPath("$.status").value("CHAIN_UNAVAILABLE"));
    }

    @Test
    @DisplayName("Failures are retried later, end as FAILED and can be queued again")
    void failuresAreRetried() throws Exception {
        gateway.failing = true;
        assertEquals(1, anchorService.processDue());
        TraceCertificate afterFirst = certificateRepository.findById(certificateId).orElseThrow();
        assertEquals(AnchorStatus.PENDING, afterFirst.getAnchorStatus());
        assertEquals(1, afterFirst.getAnchorAttempts());
        assertEquals(0, anchorService.processDue()); // the next attempt is not due yet

        afterFirst.registerAnchorFailure("again", Instant.now().minusSeconds(3600), 2);
        certificateRepository.save(afterFirst);
        TraceCertificate failed = certificateRepository.findById(certificateId).orElseThrow();
        assertEquals(AnchorStatus.FAILED, failed.getAnchorStatus());
        assertEquals(0, anchorService.processDue());

        gateway.failing = false;
        send(post("/api/v1/certificates/{id}/anchor/retry", certificateId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.anchorStatus").value("PENDING"));
        assertEquals(1, anchorService.processDue());
        verify().andExpect(jsonPath("$.status").value("VERIFIED"));
    }

    @Test
    @DisplayName("A fingerprint that was already written is confirmed without sending it again")
    void alreadyAnchoredIsConfirmed() throws Exception {
        gateway.anchored.add(hash);
        assertEquals(1, anchorService.processDue());
        assertEquals(0, gateway.sent);
        TraceCertificate certificate = certificateRepository.findById(certificateId).orElseThrow();
        assertEquals(AnchorStatus.CONFIRMED, certificate.getAnchorStatus());
        assertNull(certificate.getTxHash());
        verify().andExpect(jsonPath("$.status").value("VERIFIED"));
    }
}
