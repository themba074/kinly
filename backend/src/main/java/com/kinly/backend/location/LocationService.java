package com.kinly.backend.location;

import com.kinly.backend.audit.AuditService;
import com.kinly.backend.circles.CircleMembershipAccessService;
import com.kinly.backend.consent.SharingAuthorizationService;
import com.kinly.backend.identity.AuthenticatedAccountService;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LocationService {
    private static final Duration MAX_AGE = Duration.ofMinutes(10);
    private final AuthenticatedAccountService accounts;
    private final CircleMembershipAccessService memberships;
    private final SharingAuthorizationService authorization;
    private final LatestLocationRepository locations;
    private final LocationBatchRepository batches;
    private final AuditService audit;

    public LocationService(AuthenticatedAccountService accounts,
            CircleMembershipAccessService memberships, SharingAuthorizationService authorization,
            LatestLocationRepository locations, LocationBatchRepository batches, AuditService audit) {
        this.accounts = accounts;
        this.memberships = memberships;
        this.authorization = authorization;
        this.locations = locations;
        this.batches = batches;
        this.audit = audit;
    }

    @Transactional(noRollbackFor = LocationFailure.class)
    public BatchView uploadBatch(Jwt jwt, UUID circleId, List<LocationRequests.Sample> samples) {
        UUID subject = accounts.requireAccountId(jwt);
        if (samples == null || samples.isEmpty() || samples.size() > 100) {
            throw new LocationFailure("INVALID_LOCATION_BATCH");
        }
        var decision = authorization.authorizeSubject(subject, circleId, "LIVE_LOCATION")
                .orElseThrow(() -> denied(subject, circleId, "LOCATION_UPLOAD"));
        Instant receivedAt = Instant.now();
        var results = samples.stream().map(sample -> {
            validate(circleId, sample);
            if (!batches.insert(subject, circleId, sample, receivedAt, decision.grantVersion())) {
                return new BatchItem(sample.sampleId(), "DUPLICATE");
            }
            var outcome = locations.upsert(subject, circleId, sample, receivedAt,
                    decision.grantVersion());
            return new BatchItem(sample.sampleId(), outcome.name());
        }).toList();
        audit.record(subject, "LOCATION_UPLOAD", "LOCATION", circleId, circleId, "SUCCESS");
        return new BatchView(results);
    }

    @Transactional(noRollbackFor = LocationFailure.class)
    public UploadView upload(Jwt jwt, UUID circleId, LocationRequests.Sample sample) {
        UUID subject = accounts.requireAccountId(jwt);
        validate(circleId, sample);
        var decision = authorization.authorizeSubject(subject, circleId, "LIVE_LOCATION")
                .orElseThrow(() -> denied(subject, circleId, "LOCATION_UPLOAD"));
        var outcome = locations.upsert(subject, circleId, sample, Instant.now(), decision.grantVersion());
        audit.record(subject, "LOCATION_UPLOAD", "LOCATION", sample.sampleId(), circleId,
                "SUCCESS");
        return new UploadView(outcome.name(), sample.sampleId());
    }

    @Transactional(noRollbackFor = LocationFailure.class)
    public Optional<LocationView> read(Jwt jwt, UUID circleId, UUID subjectId) {
        UUID viewer = accounts.requireAccountId(jwt);
        if (circleId == null || subjectId == null
                || memberships.activeMembership(circleId, viewer).isEmpty()) {
            return Optional.empty();
        }
        var decision = authorization.authorize(subjectId, viewer, circleId, "LIVE_LOCATION");
        if (decision.isEmpty()) {
            audit.recordOutcome(viewer, "LOCATION_READ", "LOCATION", subjectId, circleId, "DENIED");
            return Optional.empty();
        }
        Optional<LatestLocationRepository.Row> row = locations.find(subjectId, circleId);
        if (row.isEmpty()) {
            return Optional.empty();
        }
        LatestLocationRepository.Row value = row.orElseThrow();
        boolean stale = value.capturedAt().isBefore(Instant.now().minus(MAX_AGE));
        var point = "APPROXIMATE".equals(decision.orElseThrow().precision())
                ? ServerApproximationTransform.transform(value.latitude(), value.longitude(),
                        value.accuracyMeters())
                : new ServerApproximationTransform.ApproximateLocation(value.latitude(),
                        value.longitude(), value.accuracyMeters(), 0);
        audit.record(viewer, "LOCATION_READ", "LOCATION", subjectId, circleId, "SUCCESS");
        return Optional.of(new LocationView(subjectId, circleId, point.latitude(), point.longitude(),
                point.uncertaintyMeters(), value.capturedAt(), value.receivedAt(), stale,
                decision.orElseThrow().precision()));
    }

    @Transactional(noRollbackFor = LocationFailure.class)
    public LiveLocationContracts.SubscriptionView subscribe(Jwt jwt, int protocolVersion) {
        UUID viewer = accounts.requireAccountId(jwt);
        if (protocolVersion != 1) throw new LocationFailure("UNSUPPORTED_LIVE_PROTOCOL");
        var updates = new java.util.LinkedHashMap<UUID, LiveLocationContracts.UpdateView>();
        for (UUID circleId : memberships.activeCircleIds(viewer)) {
            for (var candidate : locations.authorizedCandidates(circleId)) {
                UUID subject = candidate.subjectId();
                if (subject.equals(viewer) || updates.containsKey(subject)) continue;
                var decision = authorization.authorize(subject, viewer, circleId, "LIVE_LOCATION");
                if (decision.isEmpty()) continue;
                boolean stale = candidate.capturedAt().isBefore(Instant.now().minus(MAX_AGE));
                var point = "APPROXIMATE".equals(decision.orElseThrow().precision())
                        ? ServerApproximationTransform.transform(candidate.latitude(), candidate.longitude(),
                                candidate.accuracyMeters())
                        : new ServerApproximationTransform.ApproximateLocation(candidate.latitude(),
                                candidate.longitude(), candidate.accuracyMeters(), 0);
                updates.put(subject, new LiveLocationContracts.UpdateView(
                        UUID.nameUUIDFromBytes((subject + ":" + candidate.capturedAt()).getBytes()),
                        subject, circleId, candidate.capturedAt(), candidate.receivedAt(),
                        point.latitude(), point.longitude(), point.uncertaintyMeters(), stale,
                        decision.orElseThrow().precision()));
            }
        }
        audit.record(viewer, "LOCATION_READ", "LOCATION", viewer, null, "SUCCESS");
        return new LiveLocationContracts.SubscriptionView(1, List.copyOf(updates.values()));
    }

    private void validate(UUID circleId, LocationRequests.Sample sample) {
        if (circleId == null || sample == null || sample.sampleId() == null
                || sample.capturedAt() == null || sample.source() == null
                || sample.schemaVersion() != 1
                || !"FOREGROUND".equals(sample.source())
                || !Double.isFinite(sample.latitude()) || !Double.isFinite(sample.longitude())
                || !Double.isFinite(sample.accuracyMeters()) || sample.accuracyMeters() < 0
                || sample.accuracyMeters() > 100_000
                || sample.latitude() < -90 || sample.latitude() > 90
                || sample.longitude() < -180 || sample.longitude() > 180
                || sample.capturedAt().isAfter(Instant.now().plusSeconds(60))) {
            throw new LocationFailure("INVALID_LOCATION_SAMPLE");
        }
    }

    private LocationFailure denied(UUID subject, UUID circleId, String action) {
        audit.recordOutcome(subject, action, "LOCATION", subject, circleId, "DENIED");
        return new LocationFailure("LOCATION_NOT_AUTHORIZED");
    }

    public record UploadView(String outcome, UUID sampleId) { }
    public record BatchView(List<BatchItem> results) { }
    public record BatchItem(UUID sampleId, String outcome) { }
    public record LocationView(UUID subjectId, UUID circleId, double latitude, double longitude,
            double uncertaintyMeters, Instant capturedAt, Instant receivedAt, boolean stale,
            String precision) { }
}
