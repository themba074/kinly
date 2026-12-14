# Feature 3B proposal - location-history retention and backup expiry

**Status:** Approved - policy implementation in progress
**Date:** 2026-12-14
**Roadmap ID:** 3B

## User outcome and boundary

Kinly should retain only the location history needed for the approved product
purpose, show the subject the active rule, and make deletion verifiable across
primary data, derived views, caches, and documented backups. A member must not
inherit another member's history access from circle membership alone.

This feature decides and documents retention, expiry, deletion, and recovery
semantics. It does not ingest coordinates, add history APIs, request mobile
permissions, add a map/provider, create cloud resources, or spend money.

## Acceptance criteria

- An ADR records the approved default retention period, purpose, legal/privacy
  assumptions, exception handling, and the required product/user disclosure.
- The ADR defines expiry for precise samples, latest-location projections,
  approximate derivatives, exports, caches, audit evidence, and backups without
  retaining raw coordinates in audit records.
- Deletion is an idempotent, verifiable workflow with tombstones or opaque
  evidence sufficient to prove completion without preserving the deleted point.
- A restore cannot silently resurrect expired or deleted history; the runbook
  defines replay filtering and backup expiry evidence.
- Access remains subject-owned and grant-bound, with negative tests for
  cross-circle, revoked, paused, expired, and removed-member history access.
- Metrics and logs expose counts, ages, and job outcomes only; no coordinates,
  tokens, names, or request bodies appear.

## Proposed design

Keep retention policy and deletion orchestration in the Location module, with a
versioned policy record and UTC instants. Store precise samples and the latest
projection under separate expiry paths. Derivatives, exports, and caches inherit
the earliest applicable subject deletion deadline. A scheduled local job may
delete eligible rows in bounded batches, while a verifiable deletion record
stores only opaque subject/policy identifiers, timestamps, outcome, and policy
version.

The ADR should compare a short default (7 days), a longer care window (30
days), and no history beyond latest state. The recommendation must remain
conditional on POPIA/legal review and the adult-only local pilot purpose. Backup
expiry must state the maximum residual window and restore-time filtering; no
cloud backup or provider is introduced by this feature.

## Alternatives and trade-offs

- **Keep history indefinitely:** rejected because it conflicts with
  minimisation, coercion resistance, and the PRD's open retention decision.
- **Delete only the primary table:** rejected because caches, projections,
  exports, and backups can continue exposing sensitive movement.
- **Rely on client deletion:** rejected; deletion and authorization are
  server-owned and must be verifiable after a hostile or offline client.
- **Choose a duration without legal review:** rejected; the PRD explicitly
  requires legal/privacy review before setting the default.

## Privacy, security, reliability, accessibility, and cost

The feature reduces retained sensitive data and adds no new collection or
permission. It requires a threat-model update, deletion/recovery runbook,
bounded batch work, retry/idempotency tests, and operational alerts. User-facing
retention and deletion states must be understandable and accessible, but native
history UI belongs to the later history slice. No cloud or paid backup is
permitted under the zero-spend boundary.

## Decisions and blockers to sanity-check

- Which retention duration is acceptable for the adult-only pilot after legal
  and privacy review?
- What maximum backup residual window is acceptable, and who owns restore
  verification?
- Are any safety/legal holds allowed, and how are they time-bounded and audited
  without becoming indefinite retention?

Implementation remains blocked until the retention decision and required legal,
privacy, security, and operations review are recorded in the ADR.
