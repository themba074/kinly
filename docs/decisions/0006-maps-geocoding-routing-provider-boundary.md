# ADR 0006: Maps, geocoding, and routing provider boundary

**Status:** Accepted as a provider-neutral boundary
**Date:** 2026-12-14

## Context

Future map, place, and journey features may need tiles, address lookup, or route
estimates. Provider selection affects precise-location disclosure, POPIA
operators and subprocessors, South African coverage, data residency, latency,
retention, rate limits, pricing, and exit cost. ADR 0002 keeps the current
spending ceiling at ZAR 0 and forbids provider accounts or billable trials.

## Decision

Keep three capability-specific ports behind backend application services:

- `MapRenderer` for map/tile presentation metadata;
- `Geocoder` for explicit user-requested address lookup; and
- `RouteEstimator` for an approved journey or place operation.

Domain modules never depend on provider SDK types. Each adapter declares a
capability, provider version, data fields sent, retention behavior, rate-limit
class, and degraded-state mapping. The Location, Places, and Journeys modules
must authorize purpose, subject, circle, and precision before invoking a port.
Background samples are never sent to a provider by default. A later feature
must explicitly approve the operation and its minimum-data contract.

No provider is selected by this ADR. Evaluation must compare managed providers,
open-data/self-hosted options, and capability-specific combinations using
POPIA/operator terms, South African coverage, data location, subprocessors,
retention/deletion, pricing, rate limits, latency, outage behavior, export, and
exit cost. Selection or provisioning requires a separate approved amendment to
the zero-spend boundary.

## Degraded and privacy semantics

Timeout, rate-limit, malformed, no-result, and provider-outage outcomes are
explicit and never imply that a map, address, or route exists. Logs and metrics
contain capability, outcome, latency bucket, and provider version only; they do
not contain coordinates, query text, names, tokens, or request bodies. Provider
responses are bounded and validated before entering domain state.

## Verification and rollback

Synthetic fixtures cover success, timeout, rate limit, malformed response,
outage, and no-result for each capability without real coordinates. The ports
remain unused until a later approved feature adds a concrete adapter. Removing
or replacing an adapter is a configuration/code change behind the same ports;
no database migration or provider-side cleanup is required for this boundary.

## Consequences

The architecture avoids SDK lock-in and keeps precise-location disclosure
reviewable, at the cost of maintaining adapter contracts and capability-specific
degraded states. No account, network integration, cloud resource, or spend is
created under Feature 3C.
