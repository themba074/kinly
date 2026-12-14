# Consent and sharing threat model

**Status:** Features 2C-2D implementation baseline; 2D complete for local MVP boundary
**Last reviewed:** 14 December 2026

## Scope and assets

This baseline covers an authenticated adult's subject-owned sharing grant for
one active private circle. It stores consent state, requested future precision,
optional UTC expiry and presentation timezone, a server-derived audience
snapshot, versions, idempotency evidence, and privacy-safe audit records. It
does not collect, upload, store, transform, cache, or display location.

The circle ID, expected version, and request ID are selectors and concurrency
inputs only. The authenticated account is always the grant subject. Audience
account IDs are derived server-side and never accepted from a client.

## Threats and controls

| Threat | Required control and evidence |
|---|---|
| Administrator overrides an adult | Expose only the caller's grant, accept no subject ID, apply identical controls to every adult role, and test owner/administrator non-override. |
| Cross-circle or removed-member access | Resolve the non-revoked session, re-read active subject and viewer membership through the Circles application boundary, return uniform not-found responses, and test unknown, other-circle, left, and removed accounts. |
| Membership silently expands consent | Snapshot the eligible adult audience only after explicit confirmation; list later members as excluded; require a versioned confirmed mutation to refresh the snapshot. |
| Removed audience member retains access | Intersect the stored snapshot with live active membership on every authorization decision. Never treat a snapshot row as membership proof. |
| Stale client overwrites a newer choice | Require expected version plus UUID request ID, lock the grant, reject stale different requests, and preserve durable idempotency evidence. |
| Retry broadens or reapplies consent | Enforce subject/circle/request uniqueness and return the already-normalized result without applying a second transition. |
| Expired grant appears active | Use server time; normalize expiry to paused once, clear precision and audience, increment the version, and audit the transition. Never silently resume. |
| Client claims approximate protection | Treat precision as a disclosure ceiling only. Keep `locationCollectionActive` false; Feature 3A must approve server transformation before any coordinate exists. |
| Deceptive collection or permission UI | State that no location is collected and request no operating-system location permission, background execution, or live channel in 2C. Feature 3D requires renewed first-use confirmation. |
| Sensitive relationship data leaks | Use no-store responses; keep mobile state in memory; clear it on logout, session/membership loss, or account/circle change; exclude names, emails, tokens, bodies, and coordinates from logs and audit. |
| Offline state appears current | Persist no grant or audience on mobile and show unavailable on an offline cold start. |
| Consent mutation abuse | Bound DTOs and audience reads, use the authenticated mutation rate limit, fail closed if rate-limit state is unavailable, and expose only stable safe errors. |
| Partial grant/audience/audit update | Change current grant, audience snapshot, idempotency evidence, and privacy-safe audit entry in one database transaction. |

## Feature 2D hardening

Consent authorization and grant reads lock the current grant row before expiry
normalization or audience evaluation. This makes pause, expiry, and
authorization decisions serialize on the PostgreSQL grant row. Membership is
still re-read through the public Circles boundary in the same transaction, so a
removed or departed member cannot qualify after the membership change is
authoritative. No Redis or mobile authorization cache is introduced in 2D;
authoritative database reads are the invalidation strategy until a measured
downstream consumer requires bounded derived state.

The race matrix covers authorization versus pause, expiry, removal, stale
version retry, cross-circle identifiers, and rapid replay. A winning revocation
cannot be resurrected by a prior request because the grant version and durable
request evidence remain monotonic.

## Residual and deferred risk

Interactive physical-device accessibility and coercion review remain required.
Feature 2D owns concurrent revoke/read hardening and future cache or live-channel
invalidation. Features 3A and 3D own approximation and first location use.
Retention, notification, emergency, child/dependent, provider, and cloud risks
remain outside 2C and must not be inferred from the saved grant.
