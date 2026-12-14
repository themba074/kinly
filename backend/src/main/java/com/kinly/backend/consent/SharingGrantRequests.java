package com.kinly.backend.consent;

import java.time.Instant;
import java.util.UUID;

final class SharingGrantRequests {
    private SharingGrantRequests() {
    }

    record Change(UUID requestId, long expectedVersion, String state, String precision,
            Instant expiresAt, String expiryTimezone, boolean confirmAudience) {
    }
}
