package com.kinly.backend.circles;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Public Circles boundary used by modules that must re-check active membership. */
public interface CircleMembershipAccessService {
    Optional<ActiveMembership> activeMembership(UUID circleId, UUID accountId);

    /** Active circle IDs for a viewer, used only as input to subject authorization. */
    List<UUID> activeCircleIds(UUID accountId);

    List<AudienceMember> activeAudience(UUID circleId, UUID subjectAccountId);

    record ActiveMembership(UUID circleId, UUID accountId, String role, Instant joinedAt) {
    }

    record AudienceMember(UUID accountId, String displayName, String verifiedEmail, String role) {
    }
}
