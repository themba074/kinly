# Feature 3A proposal - server-side location approximation algorithm

**Status:** Complete - local MVP algorithm boundary
**Date:** 2026-12-14
**Roadmap ID:** 3A

## User outcome and boundary

When an adult chooses approximate sharing, Kinly must reduce disclosure on the
server before any coordinate reaches an authorised viewer. The team needs one
reviewable, deterministic algorithm contract with published uncertainty,
stability, and boundary-leakage evidence before Feature 3D can ingest or show a
foreground location.

This feature approves and documents the algorithm only. It does not add a
location endpoint, collect coordinates, request Android or iOS permissions,
store location history, select a map provider, add a cache, or start cloud
resources or spend.

## Acceptance criteria

- An ADR defines the approximation transform, precision levels, uncertainty
  representation, server-side authorization boundary, and rollback path.
- Synthetic test vectors cover equator, high latitude, southern hemisphere,
  antimeridian, polar limits, grid boundaries, repeated reads, and invalid
  input; no raw coordinate appears in logs or fixtures outside approved test
  vectors.
- The transform has a stated maximum disclosure radius and does not return a
  point more precise than the selected mode or the source accuracy permits.
- Repeated reads have an explicitly tested stability policy and cannot reveal a
  precise point by comparing adjacent cells, modes, viewers, or cache entries.
- Cross-circle, revoked-grant, paused, expired, and unauthorized requests are
  denied before transformation; no approximation result is cached as an
  authorization decision.
- The result carries uncertainty/freshness metadata and is distinguishable from
  precise mode in API and future native UI contracts.

## Proposed design

Keep the Location module as the only owner of transformation. Compare fixed
server-side grid quantization, bounded keyed jitter, and cell-plus-uncertainty
representations using synthetic vectors and a boundary-leakage analysis. The
recommended baseline is a coarse, server-controlled cell representation with
an explicit uncertainty radius and a stability window, subject to ADR review.
The transform runs only after authentication, active membership, subject grant,
purpose, and expiry checks; it never relies on a client-supplied circle or
precision claim.

The ADR must define coordinate reference handling, latitude-dependent distance
bounds, antimeridian behavior, precision ceilings, key/version rotation if a
keyed component is selected, cache rules, and how stale/low-confidence source
accuracy is presented. The implementation remains behind an interface so the
algorithm can be replaced before Feature 3D without changing authorization or
storage ownership.

## Alternatives and trade-offs

- **Client-side blur or rounding:** rejected because it exposes the precise
  coordinate to an untrusted client and cannot enforce viewer-specific policy.
- **Random jitter on every read:** rejected as a default because movement can
  appear when the subject is stationary and repeated reads can be averaged.
- **External maps/geocoding provider:** deferred; it expands privacy, cost, and
  residency scope before a provider ADR and is unnecessary for transformation.
- **Unbounded geohash output:** rejected because cell size and latitude behavior
  are not an adequate disclosure contract by themselves.

## Privacy, security, reliability, accessibility, and cost

This reduces precise-location disclosure and introduces no new collection,
permission, background work, provider, cloud, or spend. The algorithm must be
constant-time for bounded inputs, safe across retries, observable only through
aggregated outcomes, and testable without real family data. Accessibility work
belongs to Feature 3D's presentation states; this feature supplies the truthful
uncertainty semantics they must expose.

## Decisions to sanity-check

- Is the proposed uncertainty radius acceptable for the adult-only local pilot?
- Should stability be per subject, per viewer, or per sharing grant, and what
  time window prevents averaging without making the marker misleading?
- Does a future retention/cache policy require a versioned transform key, or is
  a stateless cell transform sufficient?

## Required close-out evidence

Record the approved ADR identifier, algorithm test vectors, boundary-leakage
results, cache decision, residual risks, and the explicit statement that no
location collection or mobile permission path was introduced.
