package com.kinly.backend.circles;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class MembershipRepository {
    private final JdbcTemplate jdbc;

    MembershipRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void lockCircle(UUID circleId) {
        jdbc.queryForObject("SELECT id FROM kinly_circle WHERE id = ? FOR UPDATE", UUID.class,
                circleId);
    }

    Optional<MembershipDetail> membership(UUID circleId, UUID accountId) {
        return jdbc.query("SELECT c.owner_account_id, c.name, c.state AS circle_state, "
                        + "m.account_id, m.role, m.state AS membership_state, m.joined_at "
                        + "FROM kinly_circle c LEFT JOIN circle_membership m "
                        + "ON m.circle_id = c.id AND m.account_id = ? WHERE c.id = ?",
                (rs, row) -> new MembershipDetail(
                        rs.getObject("owner_account_id", UUID.class), rs.getString("name"),
                        rs.getString("circle_state"), rs.getObject("account_id", UUID.class),
                        rs.getString("role"), rs.getString("membership_state"),
                        nullableInstant(rs.getTimestamp("joined_at"))), accountId, circleId)
                .stream().findFirst();
    }

    List<UUID> activeCircleIds(UUID accountId) {
        return jdbc.query("SELECT m.circle_id FROM circle_membership m "
                        + "JOIN kinly_circle c ON c.id = m.circle_id "
                        + "WHERE m.account_id = ? AND m.state = 'ACTIVE' AND c.state = 'ACTIVE' "
                        + "ORDER BY m.circle_id LIMIT 50",
                (rs, row) -> rs.getObject(1, UUID.class), accountId);
    }

    int activeMemberCount(UUID circleId) {
        Integer value = jdbc.queryForObject("SELECT count(*) FROM circle_membership "
                + "WHERE circle_id = ? AND state = 'ACTIVE'", Integer.class, circleId);
        return value == null ? 0 : value;
    }

    List<MemberRow> listMembers(UUID circleId) {
        return jdbc.query("SELECT m.account_id, a.verified_email, a.display_name, m.role, m.joined_at "
                        + "FROM circle_membership m JOIN identity_account a ON a.id = m.account_id "
                        + "WHERE m.circle_id = ? AND m.state = 'ACTIVE' "
                        + "ORDER BY CASE m.role WHEN 'OWNER' THEN 0 WHEN 'ADMINISTRATOR' THEN 1 ELSE 2 END, "
                        + "lower(coalesce(a.display_name, a.verified_email)), m.account_id LIMIT 50",
                (rs, row) -> new MemberRow(rs.getObject("account_id", UUID.class),
                        rs.getString("verified_email"), rs.getString("display_name"),
                        rs.getString("role"), rs.getTimestamp("joined_at").toInstant()), circleId);
    }

    List<UUID> expirePending(UUID circleId) {
        return jdbc.query("UPDATE circle_invitation SET state = 'EXPIRED', updated_at = now(), "
                        + "ended_at = now() WHERE circle_id = ? AND state = 'PENDING' "
                        + "AND expires_at <= now() RETURNING id",
                (rs, row) -> rs.getObject("id", UUID.class), circleId);
    }

    Optional<InvitationRow> invitationByRequest(UUID circleId, UUID inviterId, UUID requestId) {
        return invitations("WHERE i.circle_id = ? AND i.inviter_account_id = ? "
                + "AND i.creation_request_id = ?", circleId, inviterId, requestId).stream().findFirst();
    }

    Optional<InvitationRow> pendingInvitation(UUID circleId, String intendedEmail) {
        return invitations("WHERE i.circle_id = ? AND i.intended_email = ? AND i.state = 'PENDING'",
                circleId, intendedEmail).stream().findFirst();
    }

    InvitationRow createInvitation(UUID circleId, UUID inviterId, String email, String secretHash,
            UUID requestId, Instant expiresAt) {
        UUID id = UUID.randomUUID();
        return jdbc.queryForObject("INSERT INTO circle_invitation "
                        + "(id, circle_id, inviter_account_id, intended_email, secret_hash, "
                        + "creation_request_id, state, created_at, expires_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'PENDING', now(), ?, now()) "
                        + "RETURNING id, circle_id, inviter_account_id, intended_email, state, "
                        + "created_at, expires_at, updated_at, acceptance_request_id",
                (rs, row) -> invitation(rs, null, null), id, circleId, inviterId, email,
                secretHash, requestId, java.sql.Timestamp.from(expiresAt));
    }

    List<InvitationRow> listInvitations(UUID circleId) {
        return invitations("WHERE i.circle_id = ? ORDER BY i.created_at DESC, i.id LIMIT 50", circleId);
    }

    Optional<InvitationRow> invitationById(UUID invitationId) {
        return invitations("WHERE i.id = ?", invitationId).stream().findFirst();
    }

    Optional<InvitationRow> invitationBySecretForUpdate(String secretHash) {
        return jdbc.query("SELECT i.id, i.circle_id, i.inviter_account_id, i.intended_email, "
                        + "i.state, i.created_at, i.expires_at, i.updated_at, i.acceptance_request_id, "
                        + "c.name AS circle_name, a.display_name AS inviter_name "
                        + "FROM circle_invitation i JOIN kinly_circle c ON c.id = i.circle_id "
                        + "JOIN identity_account a ON a.id = i.inviter_account_id "
                        + "WHERE i.secret_hash = ? FOR UPDATE OF i",
                (rs, row) -> invitation(rs, rs.getString("circle_name"),
                        rs.getString("inviter_name")), secretHash).stream().findFirst();
    }

    void cancel(UUID invitationId) {
        jdbc.update("UPDATE circle_invitation SET state = 'CANCELLED', updated_at = now(), ended_at = now() "
                + "WHERE id = ? AND state = 'PENDING'", invitationId);
    }

    void decline(UUID invitationId) {
        jdbc.update("UPDATE circle_invitation SET state = 'DECLINED', updated_at = now(), ended_at = now() "
                + "WHERE id = ? AND state = 'PENDING'", invitationId);
    }

    void expire(UUID invitationId) {
        jdbc.update("UPDATE circle_invitation SET state = 'EXPIRED', updated_at = now(), ended_at = now() "
                + "WHERE id = ? AND state = 'PENDING'", invitationId);
    }

    void accept(UUID invitationId, UUID requestId) {
        jdbc.update("UPDATE circle_invitation SET state = 'ACCEPTED', acceptance_request_id = ?, "
                + "accepted_at = now(), ended_at = now(), updated_at = now() WHERE id = ? AND state = 'PENDING'",
                requestId, invitationId);
    }

    void activateMember(UUID circleId, UUID accountId) {
        jdbc.update("INSERT INTO circle_membership "
                        + "(circle_id, account_id, role, state, joined_at, role_updated_at) "
                        + "VALUES (?, ?, 'MEMBER', 'ACTIVE', now(), now()) "
                        + "ON CONFLICT (circle_id, account_id) DO UPDATE SET role = 'MEMBER', "
                        + "state = 'ACTIVE', joined_at = now(), ended_at = NULL, role_updated_at = now()",
                circleId, accountId);
    }

    void removeMember(UUID circleId, UUID accountId) {
        jdbc.update("UPDATE circle_membership SET state = 'REMOVED', ended_at = now() "
                + "WHERE circle_id = ? AND account_id = ? AND state = 'ACTIVE'", circleId, accountId);
    }

    void changeRole(UUID circleId, UUID accountId, String role) {
        jdbc.update("UPDATE circle_membership SET role = ?, role_updated_at = now() "
                + "WHERE circle_id = ? AND account_id = ? AND state = 'ACTIVE'", role, circleId,
                accountId);
    }

    void transferOwnership(UUID circleId, UUID oldOwnerId, UUID newOwnerId) {
        jdbc.update("UPDATE circle_membership SET role = 'ADMINISTRATOR', role_updated_at = now() "
                + "WHERE circle_id = ? AND account_id = ? AND state = 'ACTIVE'", circleId, oldOwnerId);
        jdbc.update("UPDATE circle_membership SET role = 'OWNER', role_updated_at = now() "
                + "WHERE circle_id = ? AND account_id = ? AND state = 'ACTIVE'", circleId, newOwnerId);
        jdbc.update("UPDATE kinly_circle SET owner_account_id = ?, updated_at = now() WHERE id = ? "
                + "AND state = 'ACTIVE'", newOwnerId, circleId);
    }

    private List<InvitationRow> invitations(String where, Object... parameters) {
        return jdbc.query("SELECT i.id, i.circle_id, i.inviter_account_id, i.intended_email, "
                        + "i.state, i.created_at, i.expires_at, i.updated_at, i.acceptance_request_id, "
                        + "c.name AS circle_name, a.display_name AS inviter_name "
                        + "FROM circle_invitation i JOIN kinly_circle c ON c.id = i.circle_id "
                        + "JOIN identity_account a ON a.id = i.inviter_account_id " + where,
                (rs, row) -> invitation(rs, rs.getString("circle_name"),
                        rs.getString("inviter_name")), parameters);
    }

    private static InvitationRow invitation(java.sql.ResultSet rs, String circleName,
            String inviterName) throws java.sql.SQLException {
        return new InvitationRow(rs.getObject("id", UUID.class),
                rs.getObject("circle_id", UUID.class),
                rs.getObject("inviter_account_id", UUID.class), rs.getString("intended_email"),
                rs.getString("state"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("expires_at").toInstant(), rs.getTimestamp("updated_at").toInstant(),
                rs.getObject("acceptance_request_id", UUID.class), circleName, inviterName);
    }

    private static Instant nullableInstant(java.sql.Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    record MembershipDetail(UUID ownerId, String circleName, String circleState, UUID accountId,
            String role, String membershipState, Instant joinedAt) {
    }

    record MemberRow(UUID accountId, String verifiedEmail, String displayName, String role,
            Instant joinedAt) {
    }

    record InvitationRow(UUID id, UUID circleId, UUID inviterId, String intendedEmail,
            String state, Instant createdAt, Instant expiresAt, Instant updatedAt,
            UUID acceptanceRequestId, String circleName, String inviterName) {
    }
}
