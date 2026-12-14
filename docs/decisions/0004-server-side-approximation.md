# ADR 0004: Server-side approximate location transform

**Status:** Accepted for Feature 3A local MVP boundary
**Date:** 2026-12-14

## Context

Approximate sharing must reduce disclosure before a coordinate leaves the
Location module. Client-side rounding is not an authorization control, and a
new random result on every read would make a stationary member appear to move
and permit averaging. Feature 3A approves the transform contract only;
foreground ingestion and presentation remain Feature 3D work.

## Decision

Use a deterministic, server-controlled 1,000-metre square grid in Web Mercator
metres for the initial approximate mode. After authorization and consent checks,
the Location module projects the precise point, wraps X at the antimeridian,
quantizes both axes to the grid, and returns the cell centre. The response also
returns an uncertainty radius equal to the source horizontal accuracy plus the
cell half-diagonal (707.2 m), rounded upward to the nearest metre. The source
accuracy is never reduced or omitted.

Inputs outside valid WGS84 latitude/longitude ranges, non-finite values, or
latitudes beyond the Web Mercator safety limit (±85.05112878°) are rejected.
The transform does not accept a client-selected cell size. The grid size and
algorithm version are server configuration and are included in the contract
metadata, not in logs or analytics.

Repeated reads of an unchanged source return the same cell centre. Crossing a
cell boundary may change the centre; the uncertainty radius makes that
transition explicit. No transform result is used as an authorization cache key
or persisted as a substitute for precise source data. A future key or grid
version requires a new ADR or amendment and migration test vectors.

## Security and privacy consequences

Authorization, active membership, purpose, grant precision, expiry, and source
freshness are evaluated before this transform. Paused, expired, revoked,
cross-circle, and unauthorized requests produce no approximation result. Raw
coordinates remain prohibited in logs, audit entries, fixtures, and client
analytics. The algorithm is deterministic, bounded, and does not call a map or
geocoding provider.

## Test-vector contract

The implementation must cover synthetic vectors for the equator, southern and
northern high latitudes, antimeridian wrap, grid-centre and grid-boundary
points, repeated reads, invalid coordinates, and source accuracies larger than
the grid. Assertions must check finite output, normalized longitude, stable
repeat results, the published uncertainty bound, and rejection before any
result is returned. Vectors use synthetic coordinates only.

## Alternatives rejected

- Client-side blur/rounding exposes precise data before policy enforcement.
- Per-read random jitter creates false movement and can be averaged.
- An external maps provider adds privacy, cost, and residency dependencies.
- Unbounded geohash output does not state a consistent metric disclosure bound.

## Rollback and follow-up

The transform remains behind a Location-module interface and is not wired to an
API in 3A. Feature 3D must add authorization integration, freshness semantics,
API contract tests, and native approximate-state presentation before any real
coordinate is collected or returned.
