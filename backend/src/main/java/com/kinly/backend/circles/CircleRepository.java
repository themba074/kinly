package com.kinly.backend.circles;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class CircleRepository {
    private final JdbcTemplate jdbc;

    CircleRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void lockAccount(UUID accountId) {
        jdbc.queryForObject("SELECT id FROM identity_account WHERE id = ? FOR UPDATE", UUID.class,
                accountId);
    }

    Optional<CircleRow> findByRequest(UUID ownerId, UUID requestId) {
        return jdbc.query("SELECT id, owner_account_id, name, state, created_at, updated_at, deleted_at "
                        + "FROM kinly_circle WHERE owner_account_id = ? AND creation_request_id = ?",
                (rs, row) -> row(rs), ownerId, requestId).stream().findFirst();
    }

    int activeMembershipCount(UUID accountId) {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM circle_membership "
                        + "WHERE account_id = ? AND state = 'ACTIVE'", Integer.class, accountId);
        return count == null ? 0 : count;
    }

    CircleRow create(UUID ownerId, UUID requestId, String name) {
        UUID id = UUID.randomUUID();
        return jdbc.queryForObject("INSERT INTO kinly_circle "
                        + "(id, owner_account_id, creation_request_id, name, state, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, 'ACTIVE', now(), now()) "
                        + "RETURNING id, owner_account_id, name, state, created_at, updated_at, deleted_at",
                (rs, row) -> row(rs), id, ownerId, requestId, name);
    }

    void addOwnerMembership(UUID circleId, UUID ownerId) {
        jdbc.update("INSERT INTO circle_membership "
                        + "(circle_id, account_id, role, state, joined_at) "
                        + "VALUES (?, ?, 'OWNER', 'ACTIVE', now())",
                circleId, ownerId);
    }

    List<MembershipRow> listActive(UUID accountId) {
        return jdbc.query("SELECT c.id, c.name, m.role, c.created_at, c.updated_at "
                        + "FROM circle_membership m JOIN kinly_circle c ON c.id = m.circle_id "
                        + "WHERE m.account_id = ? AND m.state = 'ACTIVE' AND c.state = 'ACTIVE' "
                        + "ORDER BY c.updated_at DESC, c.id LIMIT 50",
                (rs, row) -> new MembershipRow(
                        rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("role"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant()), accountId);
    }

    Optional<MembershipDetail> membership(UUID circleId, UUID accountId) {
        return jdbc.query("SELECT c.id, c.owner_account_id, c.name, c.state AS circle_state, "
                        + "m.role, m.state AS membership_state, c.created_at, c.updated_at, c.deleted_at "
                        + "FROM kinly_circle c LEFT JOIN circle_membership m "
                        + "ON m.circle_id = c.id AND m.account_id = ? WHERE c.id = ? FOR UPDATE OF c",
                (rs, row) -> new MembershipDetail(
                        rs.getObject("id", UUID.class),
                        rs.getObject("owner_account_id", UUID.class), rs.getString("name"),
                        rs.getString("circle_state"), rs.getString("role"),
                        rs.getString("membership_state"), rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant(),
                        nullableInstant(rs.getTimestamp("deleted_at"))), accountId, circleId)
                .stream().findFirst();
    }

    CircleRow rename(UUID circleId, String name) {
        return jdbc.queryForObject("UPDATE kinly_circle SET name = ?, updated_at = now() "
                        + "WHERE id = ? AND state = 'ACTIVE' "
                        + "RETURNING id, owner_account_id, name, state, created_at, updated_at, deleted_at",
                (rs, row) -> row(rs), name, circleId);
    }

    void leave(UUID circleId, UUID accountId) {
        jdbc.update("UPDATE circle_membership SET state = 'LEFT', ended_at = now() "
                        + "WHERE circle_id = ? AND account_id = ? AND state = 'ACTIVE'",
                circleId, accountId);
    }

    void delete(UUID circleId) {
        jdbc.update("UPDATE circle_membership SET state = 'REMOVED', ended_at = now() "
                        + "WHERE circle_id = ? AND state = 'ACTIVE'", circleId);
        jdbc.update("UPDATE kinly_circle SET name = NULL, state = 'DELETED', "
                        + "updated_at = now(), deleted_at = now() "
                        + "WHERE id = ? AND state = 'ACTIVE'", circleId);
    }

    private static CircleRow row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new CircleRow(rs.getObject("id", UUID.class),
                rs.getObject("owner_account_id", UUID.class), rs.getString("name"),
                rs.getString("state"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                nullableInstant(rs.getTimestamp("deleted_at")));
    }

    private static Instant nullableInstant(java.sql.Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    record CircleRow(UUID id, UUID ownerId, String name, String state, Instant createdAt,
            Instant updatedAt, Instant deletedAt) {
    }

    record MembershipRow(UUID id, String name, String role, Instant createdAt, Instant updatedAt) {
    }

    record MembershipDetail(UUID id, UUID ownerId, String name, String circleState, String role,
            String membershipState, Instant createdAt, Instant updatedAt, Instant deletedAt) {
    }
}
