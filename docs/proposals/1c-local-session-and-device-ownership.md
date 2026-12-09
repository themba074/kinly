# Feature 1C proposal - local session and device ownership

**Status:** Complete for the local MVP boundary
**Date:** 2026-12-04
**Roadmap ID:** 1C

## Outcome and boundary

The local MVP lets an authenticated account see its own bounded session and
device records, revoke one device, and clean up its local session on logout.
Device ownership is server-authorised from the authenticated identity; a
client-supplied account or device identifier never grants access. Push-token
ownership is modelled and stored only as a non-sensitive reference, but no push
provider or notification delivery is added.

This feature is local and synthetic. It does not create an AWS resource, real
provider account, real email flow, notification provider, location permission,
circle access, or hosted deployment. Managed-provider verification remains a
deferred release gate.

## Acceptance criteria

- Device registration is idempotent for an authenticated owner and bounded by
  installation identity.
- The owner can list only its own non-sensitive device/session metadata.
- The owner can revoke one device or session; repeated revocation is safe and
  future authenticated access fails closed.
- Logout clears local secure storage and requests server-side cleanup through an
  idempotent command where the local contract supports it.
- Push-token references are never returned to another account, written to logs,
  fixtures, screenshots, or analytics, and no notification is sent.
- Tests cover missing or invalid authentication, another-account access,
  another-device access, duplicate registration, repeated revoke, revoked
  session use, cache invalidation, and safe sensitive-field logging.
- Android and iOS local states cover loading, empty, success, revoked, offline,
  and unavailable conditions with accessible labels and truthful copy.

## Design and alternatives

Reuse the Identity and Devices module boundaries, versioned REST commands and
reads, existing secure mobile stores, and the transactional outbox only if a
durable event is required by the local contract. Keep controllers thin and
authorize from the authenticated principal plus server-owned records.

A client-only device list is rejected because it cannot prove ownership or
revocation. A push provider is deferred because it adds cost, permissions,
delivery semantics, and external state before the local MVP needs them.

## Effects and rollback

The feature adds session metadata and revocation state but no location or circle
data. Privacy risk is controlled by bounded fields, subject-level authorization,
short-lived caches, and sensitive-log tests. Battery impact is limited to normal
foreground API calls; no background work is introduced. Changes are reversible
through versioned migrations and repository rollback, without destructive local
or cloud operations.

## Close-out evidence

The user approved implementation on 4 December 2026. On 9 December 2026, the
24-test Docker-backed backend suite passed with no failures, errors, or skips.
It verifies authenticated and idempotent registration, bounded listing,
revocation of the current or another owned device, cross-account denial,
idempotent retry, revoked-session rejection, validation, Flyway, and the OpenAPI
contract. The close-out audit found and repaired an ownership bug that had
limited revocation to the current token's device even when the target belonged
to the same account.

Android unit, lint, debug, test-APK, and release verification passed. The Pixel
8/API 36 connected suite exercised 66 tests: the full run passed the 65
unaffected checks, and the corrected revoked-session accessibility check passed
in its targeted rerun. A later aggregate rerun failed before discovering tests
because the disposable emulator's instrumentation process crashed and the AVD
then stopped booting; this is recorded as an environment limitation rather than
a product pass. The production code did not change between the full and targeted
runs.

iOS CI run `47419184038` passed both the current simulator and official iOS 17.5
boundary jobs with 16 tests in each, including truthful revoked-session
accessibility, Keychain cleanup, Debug tests, Release build/isolation guards,
and retained UI evidence. Repository guardrails and the pinned OSV scan passed
in run `47419183842`. Managed-provider revocation, real push registration,
notification delivery, physical-device review, and hosted end-to-end behavior
remain deferred release gates; no cloud/provider resource or real-user data was
created.
