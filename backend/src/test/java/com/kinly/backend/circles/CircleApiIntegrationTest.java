package com.kinly.backend.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class CircleApiIntegrationTest {
    private static final String ISSUER = "https://issuer.example.invalid";
    private static final DockerImageName POSTGIS_IMAGE = DockerImageName
            .parse("postgis/postgis:16-3.4-alpine")
            .asCompatibleSubstituteFor("postgres");

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGIS_IMAGE)
            .withDatabaseName("kinly").withUsername("kinly").withPassword("kinly-test-only");

    @Container
    static final GenericContainer<?> redis = new GenericContainer<>("redis:7.4-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    JwtDecoder decoder;

    @MockitoBean
    IdentityProvider provider;

    @BeforeEach
    void identities() {
        when(decoder.decode(any(String.class))).thenAnswer(invocation -> {
            String token = invocation.getArgument(0);
            return jwt(token, token);
        });
        when(provider.verify(any(Jwt.class))).thenAnswer(invocation -> {
            Jwt token = invocation.getArgument(0);
            return new VerifiedIdentity(ISSUER, token.getSubject(),
                    token.getSubject() + "@example.invalid", "Circle Adult");
        });
    }

    @Test
    void createsIdempotentlyListsRenamesAndDeletesOwnedCircle() throws Exception {
        UUID requestId = UUID.randomUUID();
        String created = create("owner-a", requestId, "  Family care  ");
        JsonNode circle = new JsonMapper().readTree(created);
        UUID circleId = UUID.fromString(circle.path("id").asString());
        assertThat(circle.path("name").asString()).isEqualTo("Family care");
        assertThat(circle.path("role").asString()).isEqualTo("OWNER");

        String repeated = create("owner-a", requestId, "Ignored retry name");
        assertThat(new JsonMapper().readTree(repeated).path("id").asString())
                .isEqualTo(circleId.toString());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kinly_circle WHERE owner_account_id = "
                + "(SELECT id FROM identity_account WHERE provider_subject = 'owner-a')",
                Integer.class)).isEqualTo(1);

        mvc.perform(get("/api/v1/circles").header("Authorization", "Bearer owner-a"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Family care"))
                .andExpect(jsonPath("$[0].ownerId").doesNotExist());

        mvc.perform(patch("/api/v1/circles/" + circleId)
                        .header("Authorization", "Bearer owner-a")
                        .contentType("application/json").content("{\"name\":\"Trusted people\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Trusted people"));

        mvc.perform(delete("/api/v1/circles/" + circleId)
                        .header("Authorization", "Bearer owner-a"))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/circles/" + circleId)
                        .header("Authorization", "Bearer owner-a"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/circles").header("Authorization", "Bearer owner-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        assertThat(jdbc.queryForObject("SELECT name IS NULL FROM kinly_circle WHERE id = ?",
                Boolean.class, circleId)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_entry WHERE circle_id = ? "
                + "AND outcome = 'SUCCESS'", Integer.class, circleId)).isGreaterThanOrEqualTo(4);
    }

    @Test
    void deniesCrossCircleRenameDeleteAndLeaveWithoutDisclosingExistence() throws Exception {
        UUID circleId = UUID.fromString(new JsonMapper()
                .readTree(create("owner-b", UUID.randomUUID(), "Private circle"))
                .path("id").asString());

        mvc.perform(patch("/api/v1/circles/" + circleId)
                        .header("Authorization", "Bearer outsider-b")
                        .contentType("application/json").content("{\"name\":\"Taken\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CIRCLE_NOT_FOUND"));
        mvc.perform(delete("/api/v1/circles/" + circleId)
                        .header("Authorization", "Bearer outsider-b"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CIRCLE_NOT_FOUND"));
        mvc.perform(delete("/api/v1/circles/" + circleId + "/members/me")
                        .header("Authorization", "Bearer outsider-b"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CIRCLE_NOT_FOUND"));
        mvc.perform(get("/api/v1/circles").header("Authorization", "Bearer outsider-b"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void ownerCannotLeaveButNonOwnerCanLeaveIdempotently() throws Exception {
        UUID circleId = UUID.fromString(new JsonMapper()
                .readTree(create("owner-c", UUID.randomUUID(), "Care team"))
                .path("id").asString());
        mvc.perform(delete("/api/v1/circles/" + circleId + "/members/me")
                        .header("Authorization", "Bearer owner-c"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OWNER_MUST_DELETE_OR_TRANSFER"));

        mvc.perform(get("/api/v1/circles").header("Authorization", "Bearer member-c"))
                .andExpect(status().isOk());
        UUID memberId = jdbc.queryForObject(
                "SELECT id FROM identity_account WHERE provider_subject = 'member-c'", UUID.class);
        jdbc.update("INSERT INTO circle_membership "
                        + "(circle_id, account_id, role, state, joined_at) "
                        + "VALUES (?, ?, 'MEMBER', 'ACTIVE', now())",
                circleId, memberId);
        mvc.perform(delete("/api/v1/circles/" + circleId + "/members/me")
                        .header("Authorization", "Bearer member-c"))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/circles/" + circleId + "/members/me")
                        .header("Authorization", "Bearer member-c"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/circles").header("Authorization", "Bearer member-c"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void rejectsInvalidNamesAndRecordsPrivacySafeOutcome() throws Exception {
        mvc.perform(post("/api/v1/circles").header("Authorization", "Bearer invalid-d")
                        .contentType("application/json")
                        .content("{\"requestId\":\"" + UUID.randomUUID() + "\",\"name\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CIRCLE"))
                .andExpect(jsonPath("$.message").value("Circle details are invalid"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kinly_circle WHERE owner_account_id = "
                + "(SELECT id FROM identity_account WHERE provider_subject = 'invalid-d')",
                Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_entry "
                + "WHERE action = 'CIRCLE_CREATE' AND outcome = 'INVALID'", Integer.class))
                .isEqualTo(1);
        Integer leakedColumns = jdbc.queryForObject("SELECT count(*) FROM information_schema.columns "
                + "WHERE table_name = 'audit_entry' AND column_name IN ('name', 'email', 'token')",
                Integer.class);
        assertThat(leakedColumns).isZero();
    }

    @Test
    void authenticationIsRequiredForEveryCircleRoute() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(get("/api/v1/circles")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/circles").contentType("application/json")
                        .content("{\"requestId\":\"" + id + "\",\"name\":\"Circle\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/v1/circles/" + id).contentType("application/json")
                        .content("{\"name\":\"Circle\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/circles/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/circles/" + id + "/members/me"))
                .andExpect(status().isUnauthorized());
    }

    private String create(String token, UUID requestId, String name) throws Exception {
        return mvc.perform(post("/api/v1/circles")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("{\"requestId\":\"" + requestId + "\",\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
    }

    private static Jwt jwt(String value, String subject) {
        return Jwt.withTokenValue(value).header("alg", "RS256").issuer(ISSUER)
                .subject(subject).claim("jti", value).claim("token_use", "access")
                .claim("client_id", "synthetic-client").build();
    }
}
