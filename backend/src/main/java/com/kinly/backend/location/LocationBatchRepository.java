package com.kinly.backend.location;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class LocationBatchRepository {
    private final JdbcTemplate jdbc;

    LocationBatchRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    boolean insert(UUID subjectId, UUID circleId, LocationRequests.Sample sample,
            Instant receivedAt, long grantVersion) {
        try {
            jdbc.update("""
                    INSERT INTO location_sample(id, subject_account_id, circle_id, sample_id,
                        captured_at, received_at, position, accuracy_meters, source,
                        schema_version, grant_version)
                    VALUES (?, ?, ?, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography,
                        ?, ?, ?, ?)
                    """, UUID.randomUUID(), subjectId, circleId, sample.sampleId(),
                    Timestamp.from(sample.capturedAt()), Timestamp.from(receivedAt),
                    sample.longitude(), sample.latitude(), sample.accuracyMeters(), sample.source(),
                    sample.schemaVersion(), grantVersion);
            return true;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }
}
