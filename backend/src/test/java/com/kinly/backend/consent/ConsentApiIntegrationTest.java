package com.kinly.backend.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kinly.backend.consent.SharingAuthorizationService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
class ConsentApiIntegrationTest {
    private static final String ISSUER = "https://issuer.example.invalid";
    private static final DockerImageName POSTGIS_IMAGE = DockerImageName
            .parse("postgis/postgis:16-3.4-alpine").asCompatibleSubstituteFor("postgres");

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

    @Autowired
    SharingAuthorizationService authorization;

    @MockitoBean
    JwtDecoder decoder;

    @MockitoBean
    IdentityProvider provider;

    @BeforeEach
    void identities() {
        when(decoder.decode(any(String.class))).thenAnswer(invocation -> {
            String token = invocation.getArgument(0);
            return jwt(token);
        });
        when(provider.verify(any(Jwt.class))).thenAnswer(invocation -> {
            Jwt token = invocation.getArgument(0);
            return new VerifiedIdentity(ISSUER, token.getSubject(),
                    token.getSubject() + "@example.invalid", "Adult " + token.getSubject());
        });
    }

    @Test
    void subjectCreatesNarrowsPausesAndRetriesWithoutLocationCollection() throws Exception {
        UUID circleId = createCircle("consent-owner-a", "Consent adults");
        UUID memberId = addMember(circleId, "consent-member-a", "MEMBER");

        mvc.perform(get(path(circleId)).header("Authorization", bearer("consent-owner-a")))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.state").value("PAUSED"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.authorizedAudience.length()").value(0))
                .andExpect(jsonPath("$.excludedMembers.length()").value(1))
                .andExpect(jsonPath("$.excludedMembers[0].accountId").value(memberId.toString()))
                .andExpect(jsonPath("$.locationCollectionActive").value(false));

        UUID activationId = UUID.randomUUID();
        String activation = change(activationId, 0, "ACTIVE", "PRECISE", null, null, true);
        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-a"))
                        .contentType("application/json").content(activation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ACTIVE"))
                .andExpect(jsonPath("$.precision").value("PRECISE"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.authorizedAudience.length()").value(1))
                .andExpect(jsonPath("$.locationCollectionActive").value(false));
        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-a"))
                        .contentType("application/json").content(activation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-a"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 1, "ACTIVE", "APPROXIMATE",
                                null, null, false)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.precision").value("APPROXIMATE"))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.authorizedAudience.length()").value(1));

        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-a"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 2, "PAUSED", null, null, null, false)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("PAUSED"))
                .andExpect(jsonPath("$.precision").doesNotExist())
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.authorizedAudience.length()").value(0));

        assertThat(authorization.authorize(accountId("consent-owner-a"), memberId, circleId,
                "LIVE_LOCATION")).isEmpty();

        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-a"))
                        .contentType("application/json").content(activation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ACTIVE"))
                .andExpect(jsonPath("$.precision").value("PRECISE"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.authorizedAudience.length()").value(1));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM sharing_grant_change "
                + "WHERE circle_id = ?", Integer.class, circleId)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_entry WHERE circle_id = ? "
                + "AND action = 'SHARING_GRANT_CHANGE' AND outcome = 'SUCCESS'", Integer.class,
                circleId)).isEqualTo(3);
    }

    @Test
    void newMembersStayExcludedUntilSubjectRefreshesAudienceAndRemovalFailsClosed()
            throws Exception {
        UUID circleId = createCircle("consent-owner-b", "Snapshot adults");
        UUID firstMember = addMember(circleId, "consent-first-b", "MEMBER");
        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-b"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "ACTIVE", "PRECISE",
                                null, null, true)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.authorizedAudience.length()").value(1));

        UUID secondMember = addMember(circleId, "consent-second-b", "ADMINISTRATOR");
        mvc.perform(get(path(circleId)).header("Authorization", bearer("consent-owner-b")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.authorizedAudience.length()").value(1))
                .andExpect(jsonPath("$.excludedMembers.length()").value(1))
                .andExpect(jsonPath("$.excludedMembers[0].accountId").value(secondMember.toString()));

        UUID ownerId = accountId("consent-owner-b");
        assertThat(authorization.authorize(ownerId, firstMember, circleId, "LIVE_LOCATION"))
                .isPresent();
        assertThat(authorization.authorize(ownerId, secondMember, circleId, "LIVE_LOCATION"))
                .isEmpty();

        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-b"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 1, "ACTIVE", "PRECISE",
                                null, null, true)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.authorizedAudience.length()").value(2));
        assertThat(authorization.authorize(ownerId, secondMember, circleId, "LIVE_LOCATION"))
                .isPresent();

        jdbc.update("UPDATE circle_membership SET state = 'REMOVED', ended_at = now() "
                + "WHERE circle_id = ? AND account_id = ?", circleId, firstMember);
        assertThat(authorization.authorize(ownerId, firstMember, circleId, "LIVE_LOCATION"))
                .isEmpty();
        mvc.perform(get(path(circleId)).header("Authorization", bearer("consent-owner-b")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.authorizedAudience.length()").value(1))
                .andExpect(jsonPath("$.authorizedAudience[0].accountId").value(secondMember.toString()));
    }

    @Test
    void serverExpiresTimedGrantOnceAndRejectsStaleVersionAndInvalidTimezones() throws Exception {
        UUID circleId = createCircle("consent-owner-c", "Timed adults");
        addMember(circleId, "consent-member-c", "MEMBER");
        Instant expiry = Instant.now().plusSeconds(3600);
        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-c"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "ACTIVE", "APPROXIMATE",
                                expiry, "Africa/Johannesburg", true)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.expiresAt").exists())
                .andExpect(jsonPath("$.expiryTimezone").value("Africa/Johannesburg"));

        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-c"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "ACTIVE", "PRECISE",
                                null, null, true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHARING_VERSION_CONFLICT"));
        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-c"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 1, "ACTIVE", "PRECISE",
                                Instant.now().plusSeconds(3600), "Not/AZone", true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SHARING_GRANT"));

        jdbc.update("UPDATE sharing_grant SET expires_at = now() - interval '1 second' "
                + "WHERE circle_id = ?", circleId);
        mvc.perform(get(path(circleId)).header("Authorization", bearer("consent-owner-c")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("PAUSED"))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.expiresAt").doesNotExist());
        mvc.perform(get(path(circleId)).header("Authorization", bearer("consent-owner-c")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_entry WHERE circle_id = ? "
                + "AND action = 'SHARING_GRANT_EXPIRE'", Integer.class, circleId)).isEqualTo(1);
    }

    @Test
    void routesRequireAuthenticationMembershipAndSubjectOwnership() throws Exception {
        UUID circleId = createCircle("consent-owner-d", "Private consent");
        UUID ownerId = accountId("consent-owner-d");

        mvc.perform(get(path(circleId))).andExpect(status().isUnauthorized());
        mvc.perform(put(path(circleId)).contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "PAUSED", null, null, null, false)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(path(circleId)).header("Authorization", bearer("consent-outsider-d")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CIRCLE_NOT_FOUND"));
        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-outsider-d"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "ACTIVE", "PRECISE", null, null, true)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CIRCLE_NOT_FOUND"));

        UUID administratorId = addMember(circleId, "consent-admin-d", "ADMINISTRATOR");
        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-admin-d"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "ACTIVE", "APPROXIMATE",
                                null, null, true)))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT subject_account_id FROM sharing_grant WHERE "
                + "circle_id = ?", UUID.class, circleId)).isEqualTo(administratorId);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sharing_grant WHERE circle_id = ? "
                + "AND subject_account_id = ?", Integer.class, circleId, ownerId)).isZero();
    }

    @Test
    void activeGrantRequiresAudienceConfirmation() throws Exception {
        UUID circleId = createCircle("consent-owner-e", "Confirm audience");
        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-e"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "ACTIVE", "PRECISE", null, null, false)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AUDIENCE_CONFIRMATION_REQUIRED"));
    }

    @Test
    void foregroundLocationIsIdempotentOrderedConsentBoundAndApproximateOnRead() throws Exception {
        UUID circleId = createCircle("location-owner-a", "Location adults");
        UUID memberId = addMember(circleId, "location-member-a", "MEMBER");
        mvc.perform(put(path(circleId)).header("Authorization", bearer("location-owner-a"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "ACTIVE", "APPROXIMATE", null, null, true)))
                .andExpect(status().isOk());

        UUID sampleId = UUID.randomUUID();
        Instant capturedAt = Instant.now().minusSeconds(5);
        String sample = sample(sampleId, capturedAt,  -33.9249, 18.4241, 12);
        mvc.perform(post(locationPath(circleId)).header("Authorization", bearer("location-owner-a"))
                        .contentType("application/json").content(sample))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.outcome").value("ACCEPTED"));
        mvc.perform(post(locationPath(circleId)).header("Authorization", bearer("location-owner-a"))
                        .contentType("application/json").content(sample))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.outcome").value("DUPLICATE"));
        mvc.perform(post(locationPath(circleId)).header("Authorization", bearer("location-owner-a"))
                        .contentType("application/json")
                        .content(sample(UUID.randomUUID(), capturedAt.minusSeconds(1), -33.9, 18.4, 12)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.outcome").value("STALE"));

        mvc.perform(get(locationReadPath(circleId, accountId("location-owner-a")))
                        .header("Authorization", bearer("location-member-a")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.precision").value("APPROXIMATE"))
                .andExpect(jsonPath("$.stale").value(false))
                .andExpect(jsonPath("$.uncertaintyMeters").value(org.hamcrest.Matchers.greaterThan(700.0)));

        mvc.perform(put(path(circleId)).header("Authorization", bearer("location-owner-a"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 1, "PAUSED", null, null, null, false)))
                .andExpect(status().isOk());
        mvc.perform(get(locationReadPath(circleId, accountId("location-owner-a")))
                        .header("Authorization", bearer("location-member-a")))
                .andExpect(status().isNotFound());
        assertThat(memberId).isNotNull();
    }

    @Test
    void foregroundLocationBatchIsIdempotentPerSample() throws Exception {
        UUID circleId = createCircle("location-owner-batch", "Location batch adults");
        addMember(circleId, "location-member-batch", "MEMBER");
        mvc.perform(put(path(circleId)).header("Authorization", bearer("location-owner-batch"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "ACTIVE", "PRECISE", null, null, true)))
                .andExpect(status().isOk());
        String first = sample(UUID.randomUUID(), Instant.now().minusSeconds(4), -33.9, 18.4, 10);
        String second = sample(UUID.randomUUID(), Instant.now().minusSeconds(2), -33.91, 18.41, 11);
        String batch = "{\"samples\":[" + first + "," + second + "]}";
        mvc.perform(post(batchLocationPath(circleId)).header("Authorization", bearer("location-owner-batch"))
                        .contentType("application/json").content(batch))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.results[0].outcome").value("ACCEPTED"))
                .andExpect(jsonPath("$.results[1].outcome").value("ACCEPTED"));
        mvc.perform(post(batchLocationPath(circleId)).header("Authorization", bearer("location-owner-batch"))
                        .contentType("application/json").content(batch))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.results[0].outcome").value("DUPLICATE"))
                .andExpect(jsonPath("$.results[1].outcome").value("DUPLICATE"));
    }

    @Test
    void concurrentSameVersionMutationsSerializeWithoutResurrection() throws Exception {
        UUID circleId = createCircle("consent-owner-race", "Race adults");
        UUID memberId = addMember(circleId, "consent-member-race", "MEMBER");
        mvc.perform(put(path(circleId)).header("Authorization", bearer("consent-owner-race"))
                        .contentType("application/json")
                        .content(change(UUID.randomUUID(), 0, "ACTIVE", "PRECISE", null, null, true)))
                .andExpect(status().isOk());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> pause = executor.submit(() -> mvc.perform(
                    put(path(circleId)).header("Authorization", bearer("consent-owner-race"))
                            .contentType("application/json")
                            .content(change(UUID.randomUUID(), 1, "PAUSED", null, null, null, false)))
                    .andReturn().getResponse().getStatus());
            Future<Integer> staleResume = executor.submit(() -> mvc.perform(
                    put(path(circleId)).header("Authorization", bearer("consent-owner-race"))
                            .contentType("application/json")
                            .content(change(UUID.randomUUID(), 1, "ACTIVE", "APPROXIMATE",
                                    null, null, true)))
                    .andReturn().getResponse().getStatus());

            int first = pause.get();
            int second = staleResume.get();
            assertThat(List.of(first, second)).containsExactlyInAnyOrder(200, 409);
        } finally {
            executor.shutdownNow();
        }

        String current = mvc.perform(get(path(circleId))
                        .header("Authorization", bearer("consent-owner-race")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2))
                .andReturn().getResponse().getContentAsString();
        boolean active = new JsonMapper().readTree(current).path("state").asText()
                .equals("ACTIVE");
        assertThat(authorization.authorize(accountId("consent-owner-race"), memberId, circleId,
                "LIVE_LOCATION").isPresent()).isEqualTo(active);
    }

    private UUID createCircle(String token, String name) throws Exception {
        String body = mvc.perform(post("/api/v1/circles")
                        .header("Authorization", bearer(token)).contentType("application/json")
                        .content("{\"requestId\":\"" + UUID.randomUUID() + "\",\"name\":\""
                                + name + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(new JsonMapper().readTree(body).path("id").asString());
    }

    private UUID addMember(UUID circleId, String token, String role) throws Exception {
        mvc.perform(get("/api/v1/circles").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        UUID accountId = accountId(token);
        jdbc.update("INSERT INTO circle_membership "
                        + "(circle_id, account_id, role, state, joined_at) "
                        + "VALUES (?, ?, ?, 'ACTIVE', now())",
                circleId, accountId, role);
        return accountId;
    }

    private UUID accountId(String subject) {
        return jdbc.queryForObject("SELECT id FROM identity_account WHERE provider_subject = ?",
                UUID.class, subject);
    }

    private static String path(UUID circleId) {
        return "/api/v1/circles/" + circleId + "/sharing-grant";
    }

    private static String locationPath(UUID circleId) {
        return "/api/v1/circles/" + circleId + "/location-samples";
    }

    private static String batchLocationPath(UUID circleId) {
        return "/api/v1/circles/" + circleId + "/location-samples:batch";
    }

    private static String locationReadPath(UUID circleId, UUID subjectId) {
        return "/api/v1/circles/" + circleId + "/members/" + subjectId + "/location";
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String change(UUID requestId, long expectedVersion, String state,
            String precision, Instant expiresAt, String timezone, boolean confirmAudience) {
        return "{\"requestId\":\"" + requestId + "\",\"expectedVersion\":"
                + expectedVersion + ",\"state\":\"" + state + "\",\"precision\":"
                + nullable(precision) + ",\"expiresAt\":"
                + nullable(expiresAt == null ? null : expiresAt.toString())
                + ",\"expiryTimezone\":" + nullable(timezone) + ",\"confirmAudience\":"
                + confirmAudience + "}";
    }

    private static String nullable(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private static String sample(UUID sampleId, Instant capturedAt, double latitude,
            double longitude, double accuracyMeters) {
        return "{\"sampleId\":\"" + sampleId + "\",\"capturedAt\":\""
                + capturedAt + "\",\"latitude\":" + latitude + ",\"longitude\":"
                + longitude + ",\"accuracyMeters\":" + accuracyMeters
                + ",\"source\":\"FOREGROUND\",\"schemaVersion\":1}";
    }

    private static Jwt jwt(String subject) {
        return Jwt.withTokenValue(subject).header("alg", "RS256").issuer(ISSUER)
                .subject(subject).claim("jti", subject).claim("token_use", "access")
                .claim("client_id", "synthetic-client").build();
    }
}
