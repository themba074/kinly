package com.kinly.backend.consent;

import com.kinly.backend.audit.AuditService;
import com.kinly.backend.circles.CircleMembershipAccessService;
import com.kinly.backend.identity.AuthenticatedAccountService;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SharingGrantService implements SharingAuthorizationService {
    private static final Duration MINIMUM_EXPIRY = Duration.ofMinutes(5);
    private static final Duration MAXIMUM_EXPIRY = Duration.ofDays(30);
    private final AuthenticatedAccountService accounts;
    private final CircleMembershipAccessService memberships;
    private final SharingGrantRepository grants;
    private final AuditService audit;

    public SharingGrantService(AuthenticatedAccountService accounts,
            CircleMembershipAccessService memberships, SharingGrantRepository grants,
            AuditService audit) {
        this.accounts = accounts;
        this.memberships = memberships;
        this.grants = grants;
        this.audit = audit;
    }

    @Transactional(noRollbackFor = ConsentFailure.class)
    public GrantView get(Jwt jwt, UUID circleId) {
        UUID subjectId = accounts.requireAccountId(jwt);
        requireMembership(subjectId, circleId, "SHARING_GRANT_VIEW");
        Optional<SharingGrantRepository.GrantRow> stored = grants.findForUpdate(subjectId, circleId);
        SharingGrantRepository.GrantRow row = stored.map(value -> expireIfNeeded(subjectId, value))
                .orElse(null);
        audit.record(subjectId, "SHARING_GRANT_VIEW", "SHARING_GRANT",
                row == null ? null : row.id(), circleId, "SUCCESS");
        return view(subjectId, circleId, row);
    }

    @Transactional(noRollbackFor = ConsentFailure.class)
    public GrantView change(Jwt jwt, UUID circleId, SharingGrantRequests.Change request) {
        UUID subjectId = accounts.requireAccountId(jwt);
        requireMembership(subjectId, circleId, "SHARING_GRANT_CHANGE");
        ValidatedChange change = validate(subjectId, circleId, request);
        Optional<SharingGrantRepository.ChangeRow> prior =
                grants.changeByRequest(subjectId, circleId, request.requestId());
        if (prior.isPresent()) {
            return priorView(subjectId, circleId, prior.orElseThrow());
        }
        SharingGrantRepository.GrantRow current = expireIfNeeded(subjectId,
                grants.ensureAndLock(subjectId, circleId));
        prior = grants.changeByRequest(subjectId, circleId, request.requestId());
        if (prior.isPresent()) {
            return priorView(subjectId, circleId, prior.orElseThrow());
        }
        if (current.version() != request.expectedVersion()) {
            throw invalid(subjectId, circleId, current.id(), "SHARING_VERSION_CONFLICT");
        }
        if ("ACTIVE".equals(change.state()) && "PAUSED".equals(current.state())
                && !request.confirmAudience()) {
            throw invalid(subjectId, circleId, current.id(), "AUDIENCE_CONFIRMATION_REQUIRED");
        }

        long nextVersion = current.version() + 1;
        SharingGrantRepository.GrantRow updated = grants.update(current.id(), change.state(),
                change.precision(), change.expiresAt(), change.expiryTimezone(), nextVersion);
        boolean refreshAudience = "ACTIVE".equals(change.state()) && request.confirmAudience();
        if ("PAUSED".equals(change.state())) {
            grants.clearAudience(current.id());
        } else if (refreshAudience) {
            grants.replaceAudience(current.id(), memberships.activeAudience(circleId, subjectId)
                    .stream().map(CircleMembershipAccessService.AudienceMember::accountId).toList());
        }
        grants.recordChange(updated, request, refreshAudience, grants.audienceIds(current.id()));
        audit.record(subjectId, "SHARING_GRANT_CHANGE", "SHARING_GRANT", current.id(), circleId,
                "SUCCESS");
        return view(subjectId, circleId, updated);
    }

    @Override
    @Transactional(noRollbackFor = ConsentFailure.class)
    public Optional<SharingDecision> authorize(UUID subjectAccountId, UUID viewerAccountId,
            UUID circleId, String purpose) {
        if (!"LIVE_LOCATION".equals(purpose)
                || memberships.activeMembership(circleId, subjectAccountId).isEmpty()
                || memberships.activeMembership(circleId, viewerAccountId).isEmpty()) {
            return Optional.empty();
        }
        SharingGrantRepository.GrantRow row = grants.findForUpdate(subjectAccountId, circleId)
                .map(value -> expireIfNeeded(subjectAccountId, value)).orElse(null);
        if (row == null || !"ACTIVE".equals(row.state())
                || !grants.audienceIds(row.id()).contains(viewerAccountId)) {
            return Optional.empty();
        }
        return Optional.of(new SharingDecision(row.precision(), row.version()));
    }

    @Override
    @Transactional(noRollbackFor = ConsentFailure.class)
    public Optional<SharingDecision> authorizeSubject(UUID subjectAccountId, UUID circleId,
            String purpose) {
        if (!"LIVE_LOCATION".equals(purpose)
                || memberships.activeMembership(circleId, subjectAccountId).isEmpty()) {
            return Optional.empty();
        }
        SharingGrantRepository.GrantRow row = grants.findForUpdate(subjectAccountId, circleId)
                .map(value -> expireIfNeeded(subjectAccountId, value)).orElse(null);
        if (row == null || !"ACTIVE".equals(row.state())) {
            return Optional.empty();
        }
        return Optional.of(new SharingDecision(row.precision(), row.version()));
    }

    private GrantView view(UUID subjectId, UUID circleId,
            SharingGrantRepository.GrantRow row) {
        List<CircleMembershipAccessService.AudienceMember> eligible =
                memberships.activeAudience(circleId, subjectId);
        Set<UUID> included = row == null || !"ACTIVE".equals(row.state())
                ? Set.of() : new HashSet<>(grants.audienceIds(row.id()));
        List<AudienceView> authorized = eligible.stream().filter(member -> included.contains(member.accountId()))
                .map(this::audience).toList();
        List<AudienceView> excluded = eligible.stream().filter(member -> !included.contains(member.accountId()))
                .map(this::audience).toList();
        return new GrantView(row == null ? null : row.id(), circleId,
                row == null ? "PAUSED" : row.state(), row == null ? null : row.precision(),
                row == null ? null : row.expiresAt(), row == null ? null : row.expiryTimezone(),
                row == null ? 0 : row.version(), row == null ? null : row.updatedAt(), authorized,
                excluded, false);
    }

    private AudienceView audience(CircleMembershipAccessService.AudienceMember member) {
        return new AudienceView(member.accountId(), member.displayName(), member.verifiedEmail(),
                member.role());
    }

    private GrantView priorView(UUID subjectId, UUID circleId,
            SharingGrantRepository.ChangeRow change) {
        List<CircleMembershipAccessService.AudienceMember> eligible =
                memberships.activeAudience(circleId, subjectId);
        Set<UUID> included = new HashSet<>(grants.changeAudienceIds(change.id()));
        List<AudienceView> authorized = eligible.stream()
                .filter(member -> included.contains(member.accountId())).map(this::audience).toList();
        List<AudienceView> excluded = eligible.stream()
                .filter(member -> !included.contains(member.accountId())).map(this::audience).toList();
        return new GrantView(change.grantId(), circleId, change.state(), change.precision(),
                change.expiresAt(), change.expiryTimezone(), change.resultingVersion(),
                change.occurredAt(), authorized, excluded, false);
    }

    private SharingGrantRepository.GrantRow expireIfNeeded(UUID actorId,
            SharingGrantRepository.GrantRow row) {
        if (!"ACTIVE".equals(row.state()) || row.expiresAt() == null
                || row.expiresAt().isAfter(Instant.now())) {
            return row;
        }
        SharingGrantRepository.GrantRow expired = grants.update(row.id(), "PAUSED", null, null,
                null, row.version() + 1);
        grants.clearAudience(row.id());
        audit.record(actorId, "SHARING_GRANT_EXPIRE", "SHARING_GRANT", row.id(), row.circleId(),
                "SUCCESS");
        return expired;
    }

    private ValidatedChange validate(UUID actorId, UUID circleId,
            SharingGrantRequests.Change request) {
        if (request == null || request.requestId() == null || request.expectedVersion() < 0) {
            throw invalid(actorId, circleId, null, "INVALID_SHARING_GRANT");
        }
        if ("PAUSED".equals(request.state())) {
            if (request.precision() != null || request.expiresAt() != null
                    || request.expiryTimezone() != null || request.confirmAudience()) {
                throw invalid(actorId, circleId, null, "INVALID_SHARING_GRANT");
            }
            return new ValidatedChange("PAUSED", null, null, null);
        }
        if (!"ACTIVE".equals(request.state())
                || !("APPROXIMATE".equals(request.precision())
                    || "PRECISE".equals(request.precision()))) {
            throw invalid(actorId, circleId, null, "INVALID_SHARING_GRANT");
        }
        if ((request.expiresAt() == null) != (request.expiryTimezone() == null)) {
            throw invalid(actorId, circleId, null, "INVALID_SHARING_GRANT");
        }
        if (request.expiresAt() != null) {
            Instant now = Instant.now();
            if (request.expiresAt().isBefore(now.plus(MINIMUM_EXPIRY))
                    || request.expiresAt().isAfter(now.plus(MAXIMUM_EXPIRY))) {
                throw invalid(actorId, circleId, null, "INVALID_SHARING_GRANT");
            }
            try {
                ZoneId.of(request.expiryTimezone());
            } catch (DateTimeException exception) {
                throw invalid(actorId, circleId, null, "INVALID_SHARING_GRANT");
            }
        }
        return new ValidatedChange("ACTIVE", request.precision(), request.expiresAt(),
                request.expiryTimezone());
    }

    private void requireMembership(UUID actorId, UUID circleId, String action) {
        if (circleId == null || memberships.activeMembership(circleId, actorId).isEmpty()) {
            throw denied(actorId, circleId, null, action, "CIRCLE_NOT_FOUND");
        }
    }

    private ConsentFailure invalid(UUID actorId, UUID circleId, UUID targetId, String code) {
        audit.recordOutcome(actorId, "SHARING_GRANT_CHANGE", "SHARING_GRANT", targetId, circleId,
                "INVALID");
        return new ConsentFailure(code);
    }

    private ConsentFailure denied(UUID actorId, UUID circleId, UUID targetId, String action,
            String code) {
        audit.recordOutcome(actorId, action, "SHARING_GRANT", targetId, circleId, "DENIED");
        return new ConsentFailure(code);
    }

    private record ValidatedChange(String state, String precision, Instant expiresAt,
            String expiryTimezone) {
    }

    public record GrantView(UUID id, UUID circleId, String state, String precision,
            Instant expiresAt, String expiryTimezone, long version, Instant updatedAt,
            List<AudienceView> authorizedAudience, List<AudienceView> excludedMembers,
            boolean locationCollectionActive) {
    }

    public record AudienceView(UUID accountId, String displayName, String verifiedEmail,
            String role) {
    }
}
