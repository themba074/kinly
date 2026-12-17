# Feature 3D proposal - one authorised foreground location

**Status:** Complete - local foreground-only boundary
**Date:** 2026-12-14
**Roadmap ID:** 3D

## User outcome and boundary

An adult who has explicitly enabled sharing can send one current foreground
location sample and an authorised circle member can see a truthful latest state
with freshness, source accuracy, and approximate/precise semantics. Paused,
expired, revoked, removed, cross-circle, stale, and low-confidence states must
fail closed or be labelled honestly.

This is the first feature allowed to collect a foreground location. It excludes
background collection, offline batches, WebSockets, places, journeys, history
reads, notifications, emergency behavior, provider selection, and cloud
deployment. The server approximation contract (ADR 0004), retention policy
(ADR 0005), provider-neutral boundary (ADR 0006), and Consent/Circles rules are
dependencies, not replaced by this feature.

## Acceptance criteria

- A versioned REST contract accepts bounded, authenticated foreground samples
  with client sample ID, device timestamp, UTC instant, accuracy, and source
  metadata; duplicates are idempotent and older samples cannot replace newer
  latest state.
- Every write and read requires authenticated session, active circle
  membership, subject grant, audience, purpose, and current grant/membership
  versions. A client-supplied circle or subject ID never authorizes access.
- Approximate responses use the server transform and include uncertainty and
  freshness; precise responses still expose source accuracy and never claim
  exactness. Paused/expired/revoked/removed access returns no location.
- Backend tests cover authenticated success, validation, duplicate, out-of-order,
  impossible coordinate, stale sample, cross-circle denial, subject-consent
  denial, revocation race, and safe logs/audit.
- Android and iOS request foreground permission contextually only after an
  explanation, handle denial/reduced accuracy/lifecycle/offline/unavailable
  states, clear sensitive memory on logout or revoked membership, and never
  start background work.
- No provider receives coordinates, no history is written beyond the approved
  policy boundary, and operational metrics contain no precise location.

## Proposed design

Add a Location module behind application services and repositories. Store only
the latest accepted foreground sample in the first slice, with received time,
device time, accuracy, source, consent version, and idempotency evidence. Use
PostGIS types and UTC instants as specified by the technical baseline. Apply
authorization before persistence reads or approximation; return a DTO with
freshness, uncertainty, precision mode, and server timestamp.

Android uses the platform foreground location API and contextual permission UI;
iOS uses Core Location with reduced-accuracy and authorization-change handling.
Both clients keep the latest response in memory only and show explicit offline,
stale, denied, and unavailable states. The implementation must not add a
foreground service, background mode, map SDK, provider call, or retention job.

## Alternatives and trade-offs

- **Client-only location display:** rejected because viewers need server-side
  authorization, consent, approximation, and revocation enforcement.
- **Persist full history immediately:** rejected; history and deletion belong to
  the approved retention implementation boundary, not this first latest-state
  slice.
- **Background collection in the same feature:** rejected because platform
  battery, permission, reboot, and physical-device gates require separate 3G/3H
  proposals.
- **Provider-backed map now:** rejected because 3C deliberately kept the
  provider boundary neutral and the spending ceiling at ZAR 0.

## Privacy, security, battery, reliability, accessibility, and cost

This introduces the first sensitive coordinate handling and therefore requires
threat-model, safe-log, rate-limit, authorization, and data-minimisation review.
Foreground-only collection limits battery impact but still requires measured
request bounds and explicit stop/permission-denial behavior. All UI states need
screen-reader labels, large-text reflow, and truthful freshness/accuracy copy.
No cloud, provider, or paid service is introduced.

## Decisions to sanity-check

- What foreground refresh action and maximum request frequency should the MVP
  expose without implying continuous tracking?
- What stale threshold should distinguish “current”, “stale”, and “unavailable”
  for the latest sample?
- Should a precise latest state be visible only while the subject's grant is
  active, or also for a separately approved post-pause display purpose?

## Required close-out evidence

Record the API/schema contract, authorization matrix, ingestion/read tests,
Android/iOS permission and lifecycle tests, safe-log inspection, battery/request
limits, stale/uncertainty semantics, and all unverified physical-device or
interactive accessibility checks.
