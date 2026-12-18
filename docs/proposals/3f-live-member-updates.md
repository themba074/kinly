# Feature 3F package proposal — live authorized-member updates

## User outcome

After the Ocean Sky v2 shell is in place, an authorized viewer can receive
current member updates across all of their active circles without duplicate
people, silent audience expansion, or stale data presented as live.

## Scope

- Define a versioned WebSocket subscription for the viewer's authorized circles.
- Resolve one member once across overlapping circles, retaining only the
  circle context the viewer may know.
- Recheck active membership and sharing grants on connection, subscription,
  revoke, pause, removal, and reconnect boundaries.
- Provide explicit stale, offline, reconnecting, and unavailable states to both
  native clients; REST latest reads remain the recovery path.
- Bound event ordering, reconnect backoff, duplicate suppression, queue size,
  and safe logging.

## Exclusions

- No map provider, map SDK, background location, new permission, cloud resource,
  or paid service.
- No silent check-in, place, journey, or safety audience broadening.
- No last-known position after pause/revocation unless a separately authorized
  read still permits it and the UI labels its freshness.

## Acceptance criteria and negative tests

1. A viewer receives each authorized person once across one or more circles.
2. A cross-circle member, paused grant, removed member, and revoked audience
   never appears in the stream.
3. Reconnect resumes from a bounded cursor or safely falls back to REST latest
   reads without claiming continuity that was not verified.
4. Out-of-order, duplicate, late, and stale events are safely handled.
5. Backpressure bounds memory and disconnects with a truthful unavailable state.
6. Android and iOS lifecycle tests cover foreground/background transitions,
   logout, circle changes, network loss, reconnect, and accessibility state.
7. Logs and metrics contain event IDs, outcomes, and timings only—not tokens,
   coordinates, request bodies, or member movement details.

## Design and alternatives

Use a backend WebSocket adapter over the existing modular monolith and durable
location state. REST polling alone was rejected for latency and battery cost;
an external broker was rejected because measured scale and an ADR do not justify
it. Native clients keep lifecycle and accessibility behavior platform-specific.

## Risks and sanity checks

- Authorization must be evaluated server-side for every subscription and
  invalidation event.
- The team should confirm the cursor and retention semantics before exposing
  historical replay.
- The first implementation should use synthetic/local event fixtures only;
  provider and cloud behavior remain out of scope.
