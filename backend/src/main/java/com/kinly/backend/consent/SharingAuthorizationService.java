package com.kinly.backend.consent;

import java.util.Optional;
import java.util.UUID;

/** Public Consent boundary for later sensitive-data modules. */
public interface SharingAuthorizationService {
    Optional<SharingDecision> authorize(UUID subjectAccountId, UUID viewerAccountId,
            UUID circleId, String purpose);

    Optional<SharingDecision> authorizeSubject(UUID subjectAccountId, UUID circleId,
            String purpose);

    record SharingDecision(String precision, long grantVersion) {
    }
}
