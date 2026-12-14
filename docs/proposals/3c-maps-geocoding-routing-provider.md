# Feature 3C proposal - maps, geocoding, and routing provider boundary

**Status:** Proposed - awaiting explicit approval
**Date:** 2026-12-14
**Roadmap ID:** 3C

## User outcome and boundary

Kinly needs a replaceable provider boundary for maps, geocoding, and routing so
future location, place, and journey features can be useful without leaking more
data than necessary or creating unreviewed cost and residency obligations.

This feature selects and documents the adapter boundary and evaluation criteria.
It does not choose or provision a provider, create an account, add an SDK,
send coordinates to a third party, render a map, or spend money. ADR 0002's
ZAR 0 ceiling and managed-provider verification gate remain active.

## Acceptance criteria

- An ADR defines separate interfaces for map tiles/rendering, geocoding, and
  routing, including whether each capability is optional or server-only.
- The evaluation records POPIA/operator terms, data location and subprocessors,
  retention/deletion, pricing and rate limits, latency/coverage in South Africa,
  outage/degraded behavior, exportability, and exit cost.
- The contract states the minimum data sent per operation, forbids provider
  logging of raw coordinates where configurable, and prevents background
  location from reaching a provider unless a later approved feature requires it.
- Synthetic adapter fixtures cover success, timeout, rate limit, malformed
  result, provider outage, and no-result behavior without real coordinates.
- No account, trial, SDK, cloud resource, network integration, or billable
  service is created under this feature.

## Proposed design

Keep provider interfaces in the modular monolith behind application services.
Define capability-specific ports such as `MapRenderer`, `Geocoder`, and
`RouteEstimator`; do not expose provider SDK types to domain modules. The
Location, Places, and Journeys modules pass only the minimum authorised data
needed for an approved operation. Provider acceptance, freshness, and failure
states remain explicit and never become a claim that a route, address, or map
is available.

The ADR should compare a self-hosted/open-data adapter, a managed maps suite,
and capability-specific providers. Selection remains deferred until pricing,
legal, residency, and the zero-spend boundary are explicitly amended.

## Alternatives and trade-offs

- **Embed one provider SDK directly in mobile:** rejected because it couples
  clients to provider terms and can expose precise coordinates before server
  authorization.
- **Build a provider before the ADR:** rejected because it risks billable
  accounts, lock-in, and unreviewed cross-border processing.
- **Self-host all maps immediately:** deferred because tile storage, updates,
  operations, and South African coverage require measured need and cost review.
- **Use one provider for every capability:** considered but not assumed; maps,
  geocoding, and routing have different privacy, accuracy, and exit concerns.

## Privacy, security, reliability, accessibility, and cost

No precise location leaves the local system in this feature. The adapter
contract must support redaction/minimisation, provider outage and timeout
states, rate-limit handling, and metrics without coordinates or identifiers.
Native accessibility and map presentation belong to later approved features.
The current spending ceiling remains ZAR 0.

## Decisions to sanity-check

- Which capabilities truly require a third party versus local/open-data
  fallback for the adult-only pilot?
- What South African coverage, latency, residency, and provider retention
  thresholds are mandatory?
- When, if ever, should the roadmap amend the zero-spend ceiling for a provider
  trial or production account?

## Required close-out evidence

Record ADR approval, the capability interface and data-minimisation contract,
provider evaluation matrix, synthetic adapter fixtures, degraded-state semantics,
and explicit confirmation that no provider account, SDK, network call, or spend
was introduced.
