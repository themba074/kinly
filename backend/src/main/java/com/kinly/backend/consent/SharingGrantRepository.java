package com.kinly.backend.consent;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class SharingGrantRepository {
    private final JdbcTemplate jdbc;

    SharingGrantRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<GrantRow> find(UUID subjectId, UUID circleId) {
        return query("WHERE subject_account_id = ? AND circle_id = ?", subjectId, circleId)
                .stream().findFirst();
    }

    Optional<GrantRow> findForUpdate(UUID subjectId, UUID circleId) {
        return jdbc.query("SELECT id, subject_account_id, circle_id, state, precision, "
                        + "expires_at, expiry_timezone, version, created_at, updated_at "
                        + "FROM sharing_grant WHERE subject_account_id = ? AND circle_id = ? "
                        + "FOR UPDATE",
                (rs, row) -> grant(rs), subjectId, circleId).stream().findFirst();
    }

    GrantRow ensureAndLock(UUID subjectId, UUID circleId) {
        jdbc.update("INSERT INTO sharing_grant "
                        + "(id, subject_account_id, circle_id, purpose, state, precision, "
                        + "expires_at, expiry_timezone, version, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'LIVE_LOCATION', 'PAUSED', NULL, NULL, NULL, 0, "
                        + "now(), now()) ON CONFLICT (subject_account_id, circle_id) DO NOTHING",
                UUID.randomUUID(), subjectId, circleId);
        return jdbc.query("SELECT id, subject_account_id, circle_id, state, precision, "
                        + "expires_at, expiry_timezone, version, created_at, updated_at "
                        + "FROM sharing_grant WHERE subject_account_id = ? AND circle_id = ? "
                        + "FOR UPDATE",
                (rs, row) -> grant(rs), subjectId, circleId).stream().findFirst().orElseThrow();
    }

    Optional<ChangeRow> changeByRequest(UUID subjectId, UUID circleId, UUID requestId) {
        return jdbc.query("SELECT id, grant_id, request_id, resulting_version, state, precision, "
                        + "expires_at, expiry_timezone, occurred_at FROM "
                        + "sharing_grant_change WHERE subject_account_id = ? AND circle_id = ? "
                        + "AND request_id = ?",
                (rs, row) -> new ChangeRow(rs.getObject("id", UUID.class),
                        rs.getObject("grant_id", UUID.class), rs.getObject("request_id", UUID.class),
                        rs.getLong("resulting_version"), rs.getString("state"),
                        rs.getString("precision"), nullableInstant(rs.getTimestamp("expires_at")),
                        rs.getString("expiry_timezone"), rs.getTimestamp("occurred_at").toInstant()),
                subjectId, circleId, requestId)
                .stream().findFirst();
    }

    List<UUID> changeAudienceIds(UUID changeId) {
        return jdbc.query("SELECT account_id FROM sharing_grant_change_audience WHERE change_id = ?",
                (rs, row) -> rs.getObject("account_id", UUID.class), changeId);
    }

    List<UUID> audienceIds(UUID grantId) {
        return jdbc.query("SELECT account_id FROM sharing_grant_audience WHERE grant_id = ?",
                (rs, row) -> rs.getObject("account_id", UUID.class), grantId);
    }

    GrantRow update(UUID grantId, String state, String precision, Instant expiresAt,
            String expiryTimezone, long version) {
        return jdbc.queryForObject("UPDATE sharing_grant SET state = ?, precision = ?, "
                        + "expires_at = ?, expiry_timezone = ?, version = ?, updated_at = now() "
                        + "WHERE id = ? RETURNING id, subject_account_id, circle_id, state, "
                        + "precision, expires_at, expiry_timezone, version, created_at, updated_at",
                (rs, row) -> grant(rs), state, precision, timestamp(expiresAt), expiryTimezone,
                version, grantId);
    }

    void replaceAudience(UUID grantId, List<UUID> accountIds) {
        jdbc.update("DELETE FROM sharing_grant_audience WHERE grant_id = ?", grantId);
        for (UUID accountId : accountIds) {
            jdbc.update("INSERT INTO sharing_grant_audience (grant_id, account_id, included_at) "
                    + "VALUES (?, ?, now())", grantId, accountId);
        }
    }

    void clearAudience(UUID grantId) {
        jdbc.update("DELETE FROM sharing_grant_audience WHERE grant_id = ?", grantId);
    }

    void recordChange(GrantRow grant, SharingGrantRequests.Change request,
            boolean audienceRefreshed, List<UUID> audienceIds) {
        UUID changeId = UUID.randomUUID();
        jdbc.update("INSERT INTO sharing_grant_change (id, grant_id, subject_account_id, "
                        + "circle_id, request_id, expected_version, resulting_version, state, "
                        + "precision, expires_at, expiry_timezone, audience_refreshed, occurred_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())",
                changeId, grant.id(), grant.subjectId(), grant.circleId(),
                request.requestId(), request.expectedVersion(), grant.version(), grant.state(),
                grant.precision(), timestamp(grant.expiresAt()), grant.expiryTimezone(),
                audienceRefreshed);
        for (UUID accountId : audienceIds) {
            jdbc.update("INSERT INTO sharing_grant_change_audience (change_id, account_id) "
                    + "VALUES (?, ?)", changeId, accountId);
        }
    }

    private List<GrantRow> query(String where, Object... parameters) {
        return jdbc.query("SELECT id, subject_account_id, circle_id, state, precision, "
                        + "expires_at, expiry_timezone, version, created_at, updated_at "
                        + "FROM sharing_grant " + where,
                (rs, row) -> grant(rs), parameters);
    }

    private static GrantRow grant(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new GrantRow(rs.getObject("id", UUID.class),
                rs.getObject("subject_account_id", UUID.class),
                rs.getObject("circle_id", UUID.class), rs.getString("state"),
                rs.getString("precision"), nullableInstant(rs.getTimestamp("expires_at")),
                rs.getString("expiry_timezone"), rs.getLong("version"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private static java.sql.Timestamp timestamp(Instant value) {
        return value == null ? null : java.sql.Timestamp.from(value);
    }

    private static Instant nullableInstant(java.sql.Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    record GrantRow(UUID id, UUID subjectId, UUID circleId, String state, String precision,
            Instant expiresAt, String expiryTimezone, long version, Instant createdAt,
            Instant updatedAt) {
    }

    record ChangeRow(UUID id, UUID grantId, UUID requestId, long resultingVersion, String state,
            String precision, Instant expiresAt, String expiryTimezone, Instant occurredAt) {
    }
}
