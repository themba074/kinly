package com.kinly.backend.location;

import java.time.Instant;
import java.util.UUID;

final class LocationRequests {
    private LocationRequests() { }

    record Sample(UUID sampleId, Instant capturedAt, double latitude, double longitude,
            double accuracyMeters, String source, int schemaVersion) { }
}
