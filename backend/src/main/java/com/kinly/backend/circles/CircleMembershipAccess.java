package com.kinly.backend.circles;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
final class CircleMembershipAccess implements CircleMembershipAccessService {
    private final MembershipRepository memberships;

    CircleMembershipAccess(MembershipRepository memberships) {
        this.memberships = memberships;
    }

    @Override
    public Optional<ActiveMembership> activeMembership(UUID circleId, UUID accountId) {
        return memberships.membership(circleId, accountId)
                .filter(row -> "ACTIVE".equals(row.circleState()))
                .filter(row -> "ACTIVE".equals(row.membershipState()))
                .map(row -> new ActiveMembership(circleId, accountId, row.role(), row.joinedAt()));
    }

    @Override
    public List<UUID> activeCircleIds(UUID accountId) {
        return memberships.activeCircleIds(accountId);
    }

    @Override
    public List<AudienceMember> activeAudience(UUID circleId, UUID subjectAccountId) {
        return memberships.listMembers(circleId).stream()
                .filter(row -> !subjectAccountId.equals(row.accountId()))
                .map(row -> new AudienceMember(row.accountId(), row.displayName(),
                        row.verifiedEmail(), row.role()))
                .toList();
    }
}
