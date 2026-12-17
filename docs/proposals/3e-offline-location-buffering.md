# Feature 3E proposal - offline location buffering and batch ingestion

**Status:** Proposed - awaiting explicit approval
**Date:** 2026-12-18
**Roadmap ID:** 3E

## User outcome and boundary

When a person is temporarily offline, Kinly should preserve a bounded set of
foreground location samples and upload them safely when connectivity returns.
The viewer must not see a fabricated live state, and retries must not duplicate,
reorder, or resurrect unauthorized samples.

This feature extends the approved 3D foreground slice to bounded offline batches.
It excludes background collection, WebSockets, places, journeys, history UI,
provider/map integration, cloud deployment, and any change to the approved
30-day retention policy.

## Acceptance criteria

- A versioned batch endpoint accepts bounded samples with installation ID,
  client sample ID, device timestamp, UTC instant, accuracy, source, and schema
  version; it returns per-sample accepted, duplicate, rejected, or deferred
  outcomes.
- Backend ingestion is idempotent and order-safe for duplicate, delayed,
  out-of-order, invalid, impossible, stale, and consent-revoked samples.
- Authorization and consent are re-evaluated for every sample; a batch accepted
  while authorized cannot grant future read access after pause, expiry, removal,
  or session revocation.
- Android and iOS use bounded, encrypted-or-avoided local operational storage,
  retry only under platform connectivity policy, delete acknowledged samples,
  and clear queued sensitive data on logout or account loss.
- Queue limits, retry/backoff, age expiry, low battery, reboot, permission
  denial, offline, malformed response, and provider/network outage states are
  explicit and observable without coordinates in logs.
- Backend, Android, and iOS tests cover duplicate, out-of-order, impossible
  coordinate, stale sample, consent change, offline batch, reboot, logout
  deletion, retry, and retention boundaries.

## Proposed design

Add a bounded `POST /api/v1/location-samples:batch` contract behind the Location
module. Reuse the 3D latest-sample validation and authorization path, but record
per-sample idempotency evidence and accepted received time. The server remains
authoritative for ordering, consent, approximation, and retention. A future
transactional outbox event is allowed only for accepted samples and must be
deduplicated by sample ID.

On Android, prefer an encrypted Room-backed operational queue only if the
measured data and lifecycle requirements justify it; otherwise keep the queue
small and delete-on-ack without introducing a new persistent sensitive store.
Use WorkManager for connectivity-constrained retries, never a foreground service
or background location permission. On iOS, use protected local storage and
structured concurrency with platform background limits; do not bypass Core
Location or background execution rules.

## Alternatives and trade-offs

- **Drop every offline sample:** rejected because it undermines useful degraded
  behavior and the PRD explicitly treats offline use as normal.
- **Upload every sample immediately on a tight polling loop:** rejected for
  battery/data cost and poor reliability under Doze or iOS scheduling limits.
- **Persist an unbounded raw-coordinate queue:** rejected because it expands
  breach, logout, retention, and coercion risk.
- **Add Kafka or another broker:** rejected; at-least-once batch ingestion and a
  transactional outbox are sufficient at the current modular-monolith scale.

## Privacy, security, battery, reliability, accessibility, and cost

This increases temporary sensitive-data exposure, so queue encryption/avoidance,
logout deletion, bounded size/age, and safe crash/log handling are mandatory.
Retry policy must be battery- and network-aware and expose accessible offline,
queued, partial, and failed states. No provider, cloud resource, or spend is
introduced.

## Decisions to sanity-check

- Maximum queued samples, maximum queue age, and whether approximate samples may
  be queued when precise sharing is active.
- Whether Android Room encryption is required for the pilot or a smaller
  delete-on-ack queue is sufficient.
- The retry/backoff budget and the UI language for partial batch acceptance.

## Required close-out evidence

Record the batch API/schema contract, queue storage decision, backend idempotency
and ordering tests, Android/iOS lifecycle/offline/reboot/logout tests, retention
and consent evidence, safe-log inspection, and remaining physical-device or
background-execution limitations.
