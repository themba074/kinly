package com.kinly.backend.location;

import java.time.Instant;
import java.util.UUID;

/** Versioned values exchanged by the future authorized live-location stream. */
final class LiveLocationContracts {
    private LiveLocationContracts() { }

    record Subscription(UUID viewerId, UUID cursor, int protocolVersion) { }

    record Update(UUID eventId, UUID subjectId, UUID circleId, Instant capturedAt,
            Instant receivedAt, double latitude, double longitude, double uncertaintyMeters,
            boolean stale, String precision, long sequence) { }

    record StreamState(String state, UUID cursor, String reason) { }
}
