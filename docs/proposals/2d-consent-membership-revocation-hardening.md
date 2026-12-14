# Feature 2D proposal - consent and membership revocation hardening

**Status:** Approved - implementation in progress
**Date:** 2026-12-14
**Roadmap ID:** 2D

The user approved this complete bounded proposal on 14 December 2026.

## User outcome and boundary

When an adult pauses sharing, expires a grant, leaves a circle, or is removed,
future authorization must stop immediately even when requests race, retry, or
arrive through a previously authorized path. The server must fail closed across
Consent and Circles boundaries, invalidate any sensitive cache if one exists,
and provide abuse-case evidence without introducing a live location feature.

Feature 2D hardens the already-approved local Consent/Circles boundary. It does
not collect or return coordinates, add location permissions, add WebSockets,
create a provider or cloud resource, change retention, add child/dependent
consent, or authorize Feature 3D location sharing.

## Acceptance criteria

- Concurrent authorization and pause/expiry/removal operations never return a
  successful decision after the revocation becomes authoritative.
- A removed or departed member loses future access immediately; a stale audience
  snapshot cannot authorize them.
- Cross-circle, inactive-membership, expired-grant, and revoked-session paths
  return uniform safe denials without revealing record existence.
- Any cache or in-memory authorization state introduced by the implementation is
  bounded, keyed by the complete authorization subject, viewer, circle, purpose,
  grant version, and membership version, and is invalidated on every relevant
  grant or membership change. If no cache is needed, document that decision and
  prove repeated reads are server-authoritative.
- Grant expiry and membership removal are idempotent, ordered safely, and do not
  resurrect an older grant or audience on retry.
- Abuse tests cover replay, stale versions, rapid pause/resume, removal races,
  cross-circle identifiers, rate-limit exhaustion, and safe audit/log output.
- Backend unit and Testcontainers integration tests cover the race matrix and
  migration/contract compatibility. Android and iOS state models remain truthful
  for session loss, membership loss, unavailable state, and cleared in-memory
  audience; no location permission or collection path is added.

## Proposed design

Keep the modular-monolith boundaries introduced in 2C. Add a versioned
authorization snapshot or membership-change sequence only if the measured race
tests show the current transaction boundaries cannot prove ordering. Prefer
database row locks and transaction ordering over a new broker. Consent remains
the only module that evaluates a sharing grant; Circles exposes only public
membership facts. Any cache invalidation is explicit and testable, never an
implicit repository call.

Use deterministic server-time and version comparisons. A revocation that wins
the ordered transaction advances the grant or membership version; later stale
commands return a stable conflict/denial and cannot restore the prior audience.
Audit records contain opaque IDs, action, outcome, version, and UTC time only.

## Alternatives and trade-offs

- **Add Redis as the authority:** rejected; it creates a second correctness
  source and does not improve the local MVP race proof. PostgreSQL remains the
  authority; Redis is considered only for bounded derived state.
- **Add Kafka or a live invalidation service:** rejected; no downstream live
  location consumer exists in 2D and the architecture explicitly defers a
  broker until measured need.
- **Rely on client clearing alone:** rejected; authorization and revocation must
  fail closed server-side even with a hostile or stale client.
- **Rewrite Consent and Circles together:** rejected; explicit application
  boundaries preserve ownership and make the race evidence reviewable.

## Privacy, security, reliability, and cost

The feature reduces stale-access and coercion risk without expanding data use.
It adds concurrency and abuse tests, not location collection, permissions,
providers, background work, or spending. Any operational metric must aggregate
outcomes and omit names, emails, tokens, coordinates, and request bodies.

## Sanity checks and rollback

The team should confirm whether the current local deployment needs a real cache
invalidation mechanism before Feature 3D, or whether authoritative PostgreSQL
reads remain sufficient. The change is rollback-safe at the application level:
disable the hardened path only through a reviewed code change; never roll back
or edit an applied Flyway migration. No destructive data or infrastructure
operation is required.

## Required close-out evidence

Record the race matrix, authorization denial results, abuse tests, safe-log
inspection, Android/iOS state tests, repository CI, and any remaining physical
device or accessibility limitations in `docs/FEATURE_ROADMAP.md` and the
Consent/Circles threat-model documentation.
