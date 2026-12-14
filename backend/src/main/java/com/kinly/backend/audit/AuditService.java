package com.kinly.backend.audit;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public application boundary for privacy-safe audit evidence. */
@Service
public class AuditService {
    private final JdbcTemplate jdbc;

    public AuditService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(UUID actorId, String action, String targetType, UUID targetId,
            UUID circleId, String outcome) {
        jdbc.update("INSERT INTO audit_entry "
                        + "(id, actor_account_id, action, target_type, target_id, circle_id, "
                        + "outcome, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, now())",
                UUID.randomUUID(), actorId, action, targetType, targetId, circleId, outcome);
    }

    @Transactional
    public void recordOutcome(UUID actorId, String action, String targetType, UUID targetId,
            UUID circleId, String outcome) {
        record(actorId, action, targetType, targetId, circleId, outcome);
    }
}
