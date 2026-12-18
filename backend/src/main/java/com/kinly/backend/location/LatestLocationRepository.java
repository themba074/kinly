package com.kinly.backend.location;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class LatestLocationRepository {
    private final JdbcTemplate jdbc;

    LatestLocationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Row> find(UUID subjectId, UUID circleId) {
        return jdbc.query("""
                SELECT sample_id, captured_at, received_at, ST_Y(position::geometry),
                       ST_X(position::geometry), accuracy_meters, grant_version
                  FROM latest_location
                 WHERE subject_account_id = ? AND circle_id = ?
                """, this::map, subjectId, circleId).stream().findFirst();
    }

    java.util.List<Candidate> authorizedCandidates(UUID circleId) {
        return jdbc.query("SELECT l.subject_account_id, l.captured_at, l.received_at, "
                        + "ST_Y(l.position::geometry), ST_X(l.position::geometry), l.accuracy_meters "
                        + "FROM latest_location l JOIN circle_membership m "
                        + "ON m.circle_id = l.circle_id AND m.account_id = l.subject_account_id "
                        + "WHERE l.circle_id = ? AND m.state = 'ACTIVE' "
                        + "ORDER BY l.subject_account_id LIMIT 50",
                (rs, row) -> new Candidate(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant(),
                        rs.getTimestamp(3).toInstant(), rs.getDouble(4), rs.getDouble(5),
                        rs.getDouble(6)), circleId);
    }

    Outcome upsert(UUID subjectId, UUID circleId, LocationRequests.Sample sample,
            Instant receivedAt, long grantVersion) {
        int updated = jdbc.update("""
                INSERT INTO latest_location(subject_account_id, circle_id, sample_id,
                    captured_at, received_at, position, accuracy_meters, source, grant_version)
                VALUES (?, ?, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?, ?, ?)
                ON CONFLICT (subject_account_id, circle_id) DO UPDATE SET
                    sample_id = EXCLUDED.sample_id, captured_at = EXCLUDED.captured_at,
                    received_at = EXCLUDED.received_at, position = EXCLUDED.position,
                    accuracy_meters = EXCLUDED.accuracy_meters, source = EXCLUDED.source,
                    grant_version = EXCLUDED.grant_version
                 WHERE latest_location.captured_at < EXCLUDED.captured_at
                """, subjectId, circleId, sample.sampleId(), Timestamp.from(sample.capturedAt()),
                Timestamp.from(receivedAt),
                sample.longitude(), sample.latitude(), sample.accuracyMeters(), sample.source(),
                grantVersion);
        if (updated == 1) {
            return Outcome.ACCEPTED;
        }
        return find(subjectId, circleId).filter(row -> row.sampleId().equals(sample.sampleId()))
                .isPresent() ? Outcome.DUPLICATE : Outcome.STALE;
    }

    private Row map(ResultSet rs, int ignored) throws SQLException {
        return new Row(UUID.fromString(rs.getString(1)), rs.getTimestamp(2).toInstant(),
                rs.getTimestamp(3).toInstant(), rs.getDouble(4), rs.getDouble(5),
                rs.getDouble(6), rs.getLong(7));
    }

    enum Outcome { ACCEPTED, DUPLICATE, STALE }
    record Row(UUID sampleId, Instant capturedAt, Instant receivedAt, double latitude,
            double longitude, double accuracyMeters, long grantVersion) { }
    record Candidate(UUID subjectId, Instant capturedAt, Instant receivedAt, double latitude,
            double longitude, double accuracyMeters) { }
}
