package com.kinly.backend.location;

import java.time.Instant;
import java.util.UUID;
import java.util.List;

/** Versioned values exchanged by the future authorized live-location stream. */
final class LiveLocationContracts {
    private LiveLocationContracts() { }

    record Subscription(UUID viewerId, UUID cursor, int protocolVersion) { }

    record Update(UUID eventId, UUID subjectId, UUID circleId, Instant capturedAt,
            Instant receivedAt, double latitude, double longitude, double uncertaintyMeters,
            boolean stale, String precision, long sequence) { }

    record StreamState(String state, UUID cursor, String reason) { }
    record SubscriptionView(int protocolVersion, List<UpdateView> updates) { }
    record UpdateView(UUID eventId, UUID subjectId, UUID circleId, Instant capturedAt,
            Instant receivedAt, double latitude, double longitude, double uncertaintyMeters,
            boolean stale, String precision) { }
}
