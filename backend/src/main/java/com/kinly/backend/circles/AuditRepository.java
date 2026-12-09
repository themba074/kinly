package com.kinly.backend.circles;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class AuditRepository {
    private final JdbcTemplate jdbc;

    AuditRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void record(UUID actorId, String action, String targetType, UUID targetId,
            UUID circleId, String outcome) {
        jdbc.update("INSERT INTO audit_entry "
                        + "(id, actor_account_id, action, target_type, target_id, circle_id, outcome, occurred_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, now())",
                UUID.randomUUID(), actorId, action, targetType, targetId, circleId, outcome);
    }
}
