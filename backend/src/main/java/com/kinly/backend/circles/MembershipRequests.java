package com.kinly.backend.circles;

import java.util.UUID;

final class MembershipRequests {
    private MembershipRequests() {
    }

    record CreateInvitation(UUID requestId, String intendedEmail) {
    }

    record Secret(String secret) {
    }

    record AcceptInvitation(UUID requestId, String secret) {
    }

    record ChangeRole(UUID requestId, String role) {
    }

    record TransferOwnership(UUID requestId, UUID newOwnerAccountId) {
    }
}
