package com.kinly.backend.circles;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CircleAuditService {
    private final AuditRepository audit;

    CircleAuditService(AuditRepository audit) {
        this.audit = audit;
    }

    @Transactional
    void recordOutcome(UUID actorId, String action, String targetType, UUID targetId,
            UUID circleId, String outcome) {
        audit.record(actorId, action, targetType, targetId, circleId, outcome);
    }
}
