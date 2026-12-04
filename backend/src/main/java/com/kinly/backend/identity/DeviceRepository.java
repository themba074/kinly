package com.kinly.backend.identity;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class DeviceRepository {
    private final JdbcTemplate jdbc;

    DeviceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    boolean isSessionRevoked(String sessionKey) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity_device WHERE session_key = ? AND revoked_at IS NOT NULL)",
                Boolean.class, sessionKey));
    }

    Device register(UUID accountId, DeviceRequest request, String sessionKey) {
        UUID id = UUID.randomUUID();
        var rows = jdbc.query(
                "INSERT INTO identity_device "
                        + "(id, account_id, installation_id, platform, app_version, push_token_ref, "
                        + "session_key, created_at, last_seen_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, now(), now()) "
                        + "ON CONFLICT (account_id, installation_id) DO UPDATE SET "
                        + "platform = EXCLUDED.platform, app_version = EXCLUDED.app_version, "
                        + "push_token_ref = EXCLUDED.push_token_ref, session_key = EXCLUDED.session_key, "
                        + "last_seen_at = now(), revoked_at = NULL "
                        + "RETURNING id, platform, app_version, created_at, last_seen_at, revoked_at",
                (rs, row) -> read(rs), id, accountId, request.installationId(), request.platform(),
                request.appVersion(), request.pushTokenReference(), sessionKey);
        return rows.getFirst();
    }

    List<Device> list(UUID accountId) {
        return jdbc.query(
                "SELECT id, platform, app_version, created_at, last_seen_at, revoked_at "
                        + "FROM identity_device WHERE account_id = ? ORDER BY created_at ASC, id ASC",
                (rs, row) -> read(rs), accountId);
    }

    boolean revoke(UUID accountId, UUID deviceId, String sessionKey) {
        return jdbc.update("UPDATE identity_device SET revoked_at = COALESCE(revoked_at, now()) "
                + "WHERE id = ? AND account_id = ? AND (session_key = ? OR revoked_at IS NOT NULL)",
                deviceId, accountId, sessionKey) == 1;
    }

    private static Device read(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Device(rs.getObject("id", UUID.class), rs.getString("platform"),
                rs.getString("app_version"), instant(rs, "created_at"),
                instant(rs, "last_seen_at"), instant(rs, "revoked_at"));
    }

    private static Instant instant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        java.sql.Timestamp timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }

    record Device(UUID id, String platform, String appVersion, Instant createdAt,
            Instant lastSeenAt, Instant revokedAt) {
    }
}
