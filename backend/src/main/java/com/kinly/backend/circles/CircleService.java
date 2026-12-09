package com.kinly.backend.circles;

import com.kinly.backend.identity.AuthenticatedAccountService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CircleService {
    private static final int MAX_CIRCLES = 50;
    private final AuthenticatedAccountService accounts;
    private final CircleRepository circles;
    private final AuditRepository audit;
    private final CircleAuditService auditOutcomes;

    CircleService(AuthenticatedAccountService accounts, CircleRepository circles,
            AuditRepository audit, CircleAuditService auditOutcomes) {
        this.accounts = accounts;
        this.circles = circles;
        this.audit = audit;
        this.auditOutcomes = auditOutcomes;
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    CircleView create(Jwt jwt, CircleRequests.Create request) {
        UUID actorId = accounts.requireAccountId(jwt);
        if (request == null || request.requestId() == null) {
            return invalid(actorId, "CIRCLE_CREATE", "CIRCLE", null, null);
        }
        String name = validName(actorId, "CIRCLE_CREATE", null, request.name());
        circles.lockAccount(actorId);
        var prior = circles.findByRequest(actorId, request.requestId());
        if (prior.isPresent()) {
            if (!"ACTIVE".equals(prior.get().state())) {
                throw denied(actorId, "CIRCLE_CREATE", "CIRCLE", prior.get().id(), prior.get().id(),
                        "CIRCLE_NOT_FOUND");
            }
            return view(prior.get(), "OWNER");
        }
        if (circles.activeMembershipCount(actorId) >= MAX_CIRCLES) {
            return invalid(actorId, "CIRCLE_CREATE", "CIRCLE", null, null, "CIRCLE_LIMIT_REACHED");
        }
        CircleRepository.CircleRow created = circles.create(actorId, request.requestId(), name);
        circles.addOwnerMembership(created.id(), actorId);
        audit.record(actorId, "CIRCLE_CREATE", "CIRCLE", created.id(), created.id(), "SUCCESS");
        return view(created, "OWNER");
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    List<CircleView> list(Jwt jwt) {
        UUID actorId = accounts.requireAccountId(jwt);
        List<CircleView> result = circles.listActive(actorId).stream()
                .map(row -> new CircleView(row.id(), row.name(), row.role(), row.createdAt(),
                        row.updatedAt()))
                .toList();
        audit.record(actorId, "CIRCLE_LIST", "CIRCLE_MEMBERSHIP", null, null, "SUCCESS");
        return result;
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    CircleView rename(Jwt jwt, UUID circleId, CircleRequests.Rename request) {
        UUID actorId = accounts.requireAccountId(jwt);
        String name = validName(actorId, "CIRCLE_RENAME", circleId,
                request == null ? null : request.name());
        CircleRepository.MembershipDetail membership = requireActiveMembership(
                actorId, circleId, "CIRCLE_RENAME", "CIRCLE");
        if (!"OWNER".equals(membership.role())) {
            throw denied(actorId, "CIRCLE_RENAME", "CIRCLE", circleId, circleId,
                    "CIRCLE_NOT_FOUND");
        }
        CircleRepository.CircleRow renamed = circles.rename(circleId, name);
        audit.record(actorId, "CIRCLE_RENAME", "CIRCLE", circleId, circleId, "SUCCESS");
        return view(renamed, membership.role());
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    void leave(Jwt jwt, UUID circleId) {
        UUID actorId = accounts.requireAccountId(jwt);
        CircleRepository.MembershipDetail membership = circles.membership(circleId, actorId)
                .orElseThrow(() -> denied(actorId, "CIRCLE_LEAVE", "CIRCLE_MEMBERSHIP",
                        circleId, circleId, "CIRCLE_NOT_FOUND"));
        if ("OWNER".equals(membership.role())) {
            throw invalidFailure(actorId, "CIRCLE_LEAVE", "CIRCLE_MEMBERSHIP", circleId,
                    circleId, "OWNER_MUST_DELETE_OR_TRANSFER");
        }
        if (!"ACTIVE".equals(membership.circleState()) || membership.role() == null) {
            throw denied(actorId, "CIRCLE_LEAVE", "CIRCLE_MEMBERSHIP", circleId, circleId,
                    "CIRCLE_NOT_FOUND");
        }
        if ("ACTIVE".equals(membership.membershipState())) {
            circles.leave(circleId, actorId);
        }
        audit.record(actorId, "CIRCLE_LEAVE", "CIRCLE_MEMBERSHIP", circleId, circleId, "SUCCESS");
    }

    @Transactional(noRollbackFor = CircleFailure.class)
    void delete(Jwt jwt, UUID circleId) {
        UUID actorId = accounts.requireAccountId(jwt);
        CircleRepository.MembershipDetail membership = circles.membership(circleId, actorId)
                .orElseThrow(() -> denied(actorId, "CIRCLE_DELETE", "CIRCLE", circleId,
                        circleId, "CIRCLE_NOT_FOUND"));
        if (!actorId.equals(membership.ownerId())) {
            throw denied(actorId, "CIRCLE_DELETE", "CIRCLE", circleId, circleId,
                    "CIRCLE_NOT_FOUND");
        }
        if ("ACTIVE".equals(membership.circleState())) {
            circles.delete(circleId);
        }
        audit.record(actorId, "CIRCLE_DELETE", "CIRCLE", circleId, circleId, "SUCCESS");
    }

    private CircleRepository.MembershipDetail requireActiveMembership(UUID actorId, UUID circleId,
            String action, String targetType) {
        CircleRepository.MembershipDetail membership = circles.membership(circleId, actorId)
                .orElseThrow(() -> denied(actorId, action, targetType, circleId, circleId,
                        "CIRCLE_NOT_FOUND"));
        if (!"ACTIVE".equals(membership.circleState())
                || !"ACTIVE".equals(membership.membershipState())) {
            throw denied(actorId, action, targetType, circleId, circleId, "CIRCLE_NOT_FOUND");
        }
        return membership;
    }

    private String validName(UUID actorId, String action, UUID circleId, String candidate) {
        if (candidate == null) {
            return invalid(actorId, action, "CIRCLE", circleId, circleId);
        }
        String value = candidate.strip();
        int length = value.codePointCount(0, value.length());
        boolean control = value.codePoints().anyMatch(Character::isISOControl);
        if (length < 1 || length > 80 || control) {
            return invalid(actorId, action, "CIRCLE", circleId, circleId);
        }
        return value;
    }

    private <T> T invalid(UUID actorId, String action, String targetType, UUID targetId,
            UUID circleId) {
        return invalid(actorId, action, targetType, targetId, circleId, "INVALID_CIRCLE");
    }

    private <T> T invalid(UUID actorId, String action, String targetType, UUID targetId,
            UUID circleId, String code) {
        throw invalidFailure(actorId, action, targetType, targetId, circleId, code);
    }

    private CircleFailure invalidFailure(UUID actorId, String action, String targetType,
            UUID targetId, UUID circleId, String code) {
        auditOutcomes.recordOutcome(actorId, action, targetType, targetId, circleId, "INVALID");
        return new CircleFailure(code);
    }

    private CircleFailure denied(UUID actorId, String action, String targetType, UUID targetId,
            UUID circleId, String code) {
        auditOutcomes.recordOutcome(actorId, action, targetType, targetId, circleId, "DENIED");
        return new CircleFailure(code);
    }

    private static CircleView view(CircleRepository.CircleRow row, String role) {
        return new CircleView(row.id(), row.name(), role, row.createdAt(), row.updatedAt());
    }

    record CircleView(UUID id, String name, String role, Instant createdAt, Instant updatedAt) {
    }
}
