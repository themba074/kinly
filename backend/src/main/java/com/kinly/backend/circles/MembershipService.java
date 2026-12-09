package com.kinly.backend.circles;

import com.kinly.backend.identity.AuthenticatedAccountService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class MembershipService {
    private static final int MAX_MEMBERS = 50;
    private static final int MAX_PENDING = 50;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final AuthenticatedAccountService accounts;
    private final MembershipRepository memberships;
    private final AuditRepository audit;
    private final CircleAuditService auditOutcomes;

    MembershipService(AuthenticatedAccountService accounts, MembershipRepository memberships,
            AuditRepository audit, CircleAuditService auditOutcomes) {
        this.accounts = accounts;
        this.memberships = memberships;
        this.audit = audit;
        this.auditOutcomes = auditOutcomes;
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    InvitationCreated createInvitation(Jwt jwt, UUID circleId,
            MembershipRequests.CreateInvitation request) {
        var actor = accounts.requireAccount(jwt);
        if (request == null || request.requestId() == null) {
            throw invalid(actor.id(), "INVITATION_CREATE", "CIRCLE_INVITATION", null, circleId,
                    "INVALID_INVITATION");
        }
        String email = canonicalEmail(request.intendedEmail());
        if (email == null) {
            throw invalid(actor.id(), "INVITATION_CREATE", "CIRCLE_INVITATION", null, circleId,
                    "INVALID_INVITATION");
        }
        memberships.lockCircle(circleId);
        requireManager(actor.id(), circleId, "INVITATION_CREATE");
        expirePending(actor.id(), circleId);
        var prior = memberships.invitationByRequest(circleId, actor.id(), request.requestId());
        if (prior.isPresent()) {
            return created(prior.get(), null);
        }
        if (memberships.activeMemberCount(circleId) >= MAX_MEMBERS
                || memberships.listInvitations(circleId).stream()
                        .filter(row -> "PENDING".equals(row.state())).count() >= MAX_PENDING) {
            throw invalid(actor.id(), "INVITATION_CREATE", "CIRCLE_INVITATION", null, circleId,
                    "CIRCLE_MEMBER_LIMIT_REACHED");
        }
        if (email.equals(actor.verifiedEmail().strip().toLowerCase(Locale.ROOT))
                || memberships.listMembers(circleId).stream()
                        .anyMatch(member -> email.equals(member.verifiedEmail()
                                .strip().toLowerCase(Locale.ROOT)))) {
            throw invalid(actor.id(), "INVITATION_CREATE", "CIRCLE_INVITATION", null, circleId,
                    "INVITATION_UNAVAILABLE");
        }
        if (memberships.pendingInvitation(circleId, email).isPresent()) {
            throw invalid(actor.id(), "INVITATION_CREATE", "CIRCLE_INVITATION", null, circleId,
                    "INVITATION_UNAVAILABLE");
        }
        String secret = secret();
        var invitation = memberships.createInvitation(circleId, actor.id(), email, hash(secret),
                request.requestId(), Instant.now().plus(7, ChronoUnit.DAYS));
        audit.record(actor.id(), "INVITATION_CREATE", "CIRCLE_INVITATION", invitation.id(),
                circleId, "SUCCESS");
        return created(invitation, secret);
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    List<MemberView> listMembers(Jwt jwt, UUID circleId) {
        UUID actorId = accounts.requireAccountId(jwt);
        requireActive(actorId, circleId, "MEMBERSHIP_LIST");
        List<MemberView> result = memberships.listMembers(circleId).stream()
                .map(row -> new MemberView(row.accountId(), row.displayName(), row.verifiedEmail(),
                        row.role(), row.joinedAt()))
                .toList();
        audit.record(actorId, "MEMBERSHIP_LIST", "CIRCLE_MEMBERSHIP", null, circleId, "SUCCESS");
        return result;
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    List<InvitationView> listInvitations(Jwt jwt, UUID circleId) {
        UUID actorId = accounts.requireAccountId(jwt);
        memberships.lockCircle(circleId);
        requireManager(actorId, circleId, "INVITATION_LIST");
        expirePending(actorId, circleId);
        List<InvitationView> result = memberships.listInvitations(circleId).stream()
                .map(this::view).toList();
        audit.record(actorId, "INVITATION_LIST", "CIRCLE_INVITATION", null, circleId, "SUCCESS");
        return result;
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    InvitationReview review(Jwt jwt, MembershipRequests.Secret request) {
        var actor = accounts.requireAccount(jwt);
        var invitation = requireRecipientInvitation(actor, request == null ? null : request.secret(),
                "INVITATION_REVIEW");
        audit.record(actor.id(), "INVITATION_REVIEW", "CIRCLE_INVITATION", invitation.id(),
                invitation.circleId(), "SUCCESS");
        return review(invitation);
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    MemberView accept(Jwt jwt, MembershipRequests.AcceptInvitation request) {
        var actor = accounts.requireAccount(jwt);
        if (request == null || request.requestId() == null) {
            throw invalid(actor.id(), "INVITATION_ACCEPT", "CIRCLE_INVITATION", null, null,
                    "INVALID_INVITATION");
        }
        String supplied = validSecret(actor.id(), "INVITATION_ACCEPT",
                request.secret());
        var invitation = memberships.invitationBySecretForUpdate(hash(supplied))
                .orElseThrow(() -> denied(actor.id(), "INVITATION_ACCEPT", "CIRCLE_INVITATION",
                        null, null, "INVITATION_UNAVAILABLE"));
        requireRecipient(actor, invitation, "INVITATION_ACCEPT");
        if ("ACCEPTED".equals(invitation.state())
                && request.requestId().equals(invitation.acceptanceRequestId())) {
            return memberships.listMembers(invitation.circleId()).stream()
                    .filter(row -> actor.id().equals(row.accountId())).findFirst()
                    .map(row -> new MemberView(row.accountId(), row.displayName(),
                            row.verifiedEmail(), row.role(), row.joinedAt()))
                    .orElseThrow(() -> denied(actor.id(), "INVITATION_ACCEPT",
                            "CIRCLE_INVITATION", invitation.id(), invitation.circleId(),
                            "INVITATION_UNAVAILABLE"));
        }
        requirePending(actor.id(), invitation, "INVITATION_ACCEPT");
        memberships.lockCircle(invitation.circleId());
        if (memberships.activeMemberCount(invitation.circleId()) >= MAX_MEMBERS) {
            throw invalid(actor.id(), "INVITATION_ACCEPT", "CIRCLE_INVITATION", invitation.id(),
                    invitation.circleId(), "CIRCLE_MEMBER_LIMIT_REACHED");
        }
        memberships.activateMember(invitation.circleId(), actor.id());
        memberships.accept(invitation.id(), request.requestId());
        audit.record(actor.id(), "INVITATION_ACCEPT", "CIRCLE_INVITATION", invitation.id(),
                invitation.circleId(), "SUCCESS");
        return memberships.listMembers(invitation.circleId()).stream()
                .filter(row -> actor.id().equals(row.accountId())).findFirst()
                .map(row -> new MemberView(row.accountId(), row.displayName(), row.verifiedEmail(),
                        row.role(), row.joinedAt())).orElseThrow();
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    void decline(Jwt jwt, MembershipRequests.Secret request) {
        var actor = accounts.requireAccount(jwt);
        var invitation = requireRecipientInvitation(actor, request == null ? null : request.secret(),
                "INVITATION_DECLINE");
        memberships.decline(invitation.id());
        audit.record(actor.id(), "INVITATION_DECLINE", "CIRCLE_INVITATION", invitation.id(),
                invitation.circleId(), "SUCCESS");
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    void cancel(Jwt jwt, UUID circleId, UUID invitationId) {
        UUID actorId = accounts.requireAccountId(jwt);
        memberships.lockCircle(circleId);
        requireManager(actorId, circleId, "INVITATION_CANCEL");
        var invitation = memberships.invitationById(invitationId)
                .filter(row -> circleId.equals(row.circleId()))
                .orElseThrow(() -> denied(actorId, "INVITATION_CANCEL", "CIRCLE_INVITATION",
                        invitationId, circleId, "INVITATION_UNAVAILABLE"));
        if ("PENDING".equals(invitation.state())) {
            memberships.cancel(invitationId);
        } else if (!"CANCELLED".equals(invitation.state())) {
            throw denied(actorId, "INVITATION_CANCEL", "CIRCLE_INVITATION", invitationId,
                    circleId, "INVITATION_UNAVAILABLE");
        }
        audit.record(actorId, "INVITATION_CANCEL", "CIRCLE_INVITATION", invitationId, circleId,
                "SUCCESS");
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    MemberView changeRole(Jwt jwt, UUID circleId, UUID accountId,
            MembershipRequests.ChangeRole request) {
        UUID actorId = accounts.requireAccountId(jwt);
        memberships.lockCircle(circleId);
        var owner = requireOwner(actorId, circleId, "MEMBERSHIP_ROLE_CHANGE");
        if (request == null || request.requestId() == null
                || !("ADMINISTRATOR".equals(request.role()) || "MEMBER".equals(request.role()))
                || actorId.equals(accountId)) {
            throw invalid(actorId, "MEMBERSHIP_ROLE_CHANGE", "CIRCLE_MEMBERSHIP", accountId,
                    circleId, "INVALID_MEMBERSHIP");
        }
        var target = requireActive(accountId, circleId, "MEMBERSHIP_ROLE_CHANGE");
        if ("OWNER".equals(target.role())) {
            throw invalid(actorId, "MEMBERSHIP_ROLE_CHANGE", "CIRCLE_MEMBERSHIP", accountId,
                    circleId, "INVALID_MEMBERSHIP");
        }
        memberships.changeRole(circleId, accountId, request.role());
        audit.record(actorId, "MEMBERSHIP_ROLE_CHANGE", "CIRCLE_MEMBERSHIP", accountId, circleId,
                "SUCCESS");
        return memberships.listMembers(circleId).stream().filter(row -> accountId.equals(row.accountId()))
                .map(row -> new MemberView(row.accountId(), row.displayName(), row.verifiedEmail(),
                        row.role(), row.joinedAt())).findFirst().orElseThrow();
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    void remove(Jwt jwt, UUID circleId, UUID accountId) {
        UUID actorId = accounts.requireAccountId(jwt);
        memberships.lockCircle(circleId);
        var actor = requireManager(actorId, circleId, "MEMBERSHIP_REMOVE");
        if (actorId.equals(accountId)) {
            throw invalid(actorId, "MEMBERSHIP_REMOVE", "CIRCLE_MEMBERSHIP", accountId, circleId,
                    "INVALID_MEMBERSHIP");
        }
        var target = memberships.membership(circleId, accountId)
                .orElseThrow(() -> denied(actorId, "MEMBERSHIP_REMOVE", "CIRCLE_MEMBERSHIP",
                        accountId, circleId, "CIRCLE_NOT_FOUND"));
        if ("OWNER".equals(target.role())
                || ("ADMINISTRATOR".equals(actor.role()) && !"MEMBER".equals(target.role()))) {
            throw denied(actorId, "MEMBERSHIP_REMOVE", "CIRCLE_MEMBERSHIP", accountId, circleId,
                    "CIRCLE_NOT_FOUND");
        }
        if ("ACTIVE".equals(target.membershipState())) {
            memberships.removeMember(circleId, accountId);
        }
        audit.record(actorId, "MEMBERSHIP_REMOVE", "CIRCLE_MEMBERSHIP", accountId, circleId,
                "SUCCESS");
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    MemberView transfer(Jwt jwt, UUID circleId, MembershipRequests.TransferOwnership request) {
        UUID actorId = accounts.requireAccountId(jwt);
        memberships.lockCircle(circleId);
        requireOwner(actorId, circleId, "OWNERSHIP_TRANSFER");
        if (request == null || request.requestId() == null || request.newOwnerAccountId() == null
                || actorId.equals(request.newOwnerAccountId())) {
            throw invalid(actorId, "OWNERSHIP_TRANSFER", "CIRCLE_MEMBERSHIP", null, circleId,
                    "INVALID_MEMBERSHIP");
        }
        var target = requireActive(request.newOwnerAccountId(), circleId, "OWNERSHIP_TRANSFER");
        if ("OWNER".equals(target.role())) {
            throw invalid(actorId, "OWNERSHIP_TRANSFER", "CIRCLE_MEMBERSHIP",
                    request.newOwnerAccountId(), circleId, "INVALID_MEMBERSHIP");
        }
        memberships.transferOwnership(circleId, actorId, request.newOwnerAccountId());
        audit.record(actorId, "OWNERSHIP_TRANSFER", "CIRCLE_MEMBERSHIP",
                request.newOwnerAccountId(), circleId, "SUCCESS");
        return memberships.listMembers(circleId).stream()
                .filter(row -> request.newOwnerAccountId().equals(row.accountId())).findFirst()
                .map(row -> new MemberView(row.accountId(), row.displayName(), row.verifiedEmail(),
                        row.role(), row.joinedAt())).orElseThrow();
    }

    private MembershipRepository.MembershipDetail requireActive(UUID actorId, UUID circleId,
            String action) {
        var detail = memberships.membership(circleId, actorId)
                .orElseThrow(() -> denied(actorId, action, "CIRCLE_MEMBERSHIP", actorId, circleId,
                        "CIRCLE_NOT_FOUND"));
        if (!"ACTIVE".equals(detail.circleState()) || !"ACTIVE".equals(detail.membershipState())) {
            throw denied(actorId, action, "CIRCLE_MEMBERSHIP", actorId, circleId,
                    "CIRCLE_NOT_FOUND");
        }
        return detail;
    }

    private MembershipRepository.MembershipDetail requireManager(UUID actorId, UUID circleId,
            String action) {
        var detail = requireActive(actorId, circleId, action);
        if (!("OWNER".equals(detail.role()) || "ADMINISTRATOR".equals(detail.role()))) {
            throw denied(actorId, action, "CIRCLE_MEMBERSHIP", actorId, circleId,
                    "CIRCLE_NOT_FOUND");
        }
        return detail;
    }

    private MembershipRepository.MembershipDetail requireOwner(UUID actorId, UUID circleId,
            String action) {
        var detail = requireActive(actorId, circleId, action);
        if (!"OWNER".equals(detail.role())) {
            throw denied(actorId, action, "CIRCLE_MEMBERSHIP", actorId, circleId,
                    "CIRCLE_NOT_FOUND");
        }
        return detail;
    }

    private MembershipRepository.InvitationRow requireRecipientInvitation(
            AuthenticatedAccountService.AuthenticatedAccount actor, String secret, String action) {
        String supplied = validSecret(actor.id(), action, secret);
        var invitation = memberships.invitationBySecretForUpdate(hash(supplied))
                .orElseThrow(() -> denied(actor.id(), action, "CIRCLE_INVITATION", null, null,
                        "INVITATION_UNAVAILABLE"));
        requireRecipient(actor, invitation, action);
        requirePending(actor.id(), invitation, action);
        return invitation;
    }

    private void requireRecipient(AuthenticatedAccountService.AuthenticatedAccount actor,
            MembershipRepository.InvitationRow invitation, String action) {
        String email = actor.verifiedEmail().strip().toLowerCase(Locale.ROOT);
        if (!email.equals(invitation.intendedEmail())) {
            throw denied(actor.id(), action, "CIRCLE_INVITATION", invitation.id(),
                    invitation.circleId(), "INVITATION_UNAVAILABLE");
        }
    }

    private void requirePending(UUID actorId, MembershipRepository.InvitationRow invitation,
            String action) {
        if (!"PENDING".equals(invitation.state())) {
            throw denied(actorId, action, "CIRCLE_INVITATION", invitation.id(),
                    invitation.circleId(), "INVITATION_UNAVAILABLE");
        }
        if (!invitation.expiresAt().isAfter(Instant.now())) {
            memberships.expire(invitation.id());
            audit.record(actorId, "INVITATION_EXPIRE", "CIRCLE_INVITATION", invitation.id(),
                    invitation.circleId(), "SUCCESS");
            throw denied(actorId, action, "CIRCLE_INVITATION", invitation.id(),
                    invitation.circleId(), "INVITATION_UNAVAILABLE");
        }
    }

    private String validSecret(UUID actorId, String action, String candidate) {
        if (candidate == null || candidate.length() < 40 || candidate.length() > 64
                || !candidate.matches("[A-Za-z0-9_-]+")) {
            throw denied(actorId, action, "CIRCLE_INVITATION", null, null,
                    "INVITATION_UNAVAILABLE");
        }
        return candidate;
    }

    private void expirePending(UUID actorId, UUID circleId) {
        memberships.expirePending(circleId).forEach(invitationId ->
                audit.record(actorId, "INVITATION_EXPIRE", "CIRCLE_INVITATION", invitationId,
                        circleId, "SUCCESS"));
    }

    private static String canonicalEmail(String candidate) {
        if (candidate == null) {
            return null;
        }
        String value = candidate.strip().toLowerCase(Locale.ROOT);
        return value.length() <= 320 && value.matches("[^@\\s]+@[^@\\s]+") ? value : null;
    }

    private static String secret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String secret) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(secret.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private CircleFailure invalid(UUID actorId, String action, String targetType, UUID targetId,
            UUID circleId, String code) {
        auditOutcomes.recordOutcome(actorId, action, targetType, targetId, circleId, "INVALID");
        return new CircleFailure(code);
    }

    private CircleFailure denied(UUID actorId, String action, String targetType, UUID targetId,
            UUID circleId, String code) {
        auditOutcomes.recordOutcome(actorId, action, targetType, targetId, circleId, "DENIED");
        return new CircleFailure(code);
    }

    private InvitationCreated created(MembershipRepository.InvitationRow row, String secret) {
        return new InvitationCreated(row.id(), row.circleId(), row.intendedEmail(), row.state(),
                row.expiresAt(), secret);
    }

    private InvitationView view(MembershipRepository.InvitationRow row) {
        return new InvitationView(row.id(), row.intendedEmail(), row.state(), row.expiresAt(),
                row.createdAt());
    }

    private InvitationReview review(MembershipRepository.InvitationRow row) {
        return new InvitationReview(row.id(), row.circleId(), row.circleName(), row.inviterName(),
                "MEMBER", row.expiresAt());
    }

    record InvitationCreated(UUID id, UUID circleId, String intendedEmail, String state,
            Instant expiresAt, String secret) {
    }

    record InvitationView(UUID id, String intendedEmail, String state, Instant expiresAt,
            Instant createdAt) {
    }

    record InvitationReview(UUID id, UUID circleId, String circleName, String inviterDisplayName,
            String role, Instant expiresAt) {
    }

    record MemberView(UUID accountId, String displayName, String verifiedEmail, String role,
            Instant joinedAt) {
    }
}
