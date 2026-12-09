# Feature 2A proposal - private circle lifecycle

**Status:** Complete
**Date:** 2026-12-09  
**Roadmap ID:** 2A

The user approved this complete bounded proposal on 9 December 2026.

## User outcome and boundary

An authenticated adult can create a private circle, see only circles they
belong to, choose one as the current UI context, rename a circle they own,
leave a circle they do not own, and delete a circle they own after explicit
confirmation. Empty, loading, offline, unavailable, validation, forbidden, and
destructive-confirmation states are truthful and accessible on Android and iOS.

This is the first local Circles-module slice. It does not invite or remove
members, transfer ownership, add administrators, collect consent, show members'
locations, add a map, request a sensitive permission, send notifications, or
create provider or cloud resources. Feature 2B owns invitations and membership
management; Features 2C and 2D own sharing consent and hardened revocation.

## Acceptance criteria

- Every command and read requires an authenticated, non-revoked session and
  resolves the caller's account on the server.
- Create adds one active private circle and one active `OWNER` membership in a
  single transaction. A client request ID makes a retried create idempotent.
- Circle names contain 1-80 visible characters after trimming, reject control
  characters, and are never written to logs, metrics, or safe error bodies.
  Duplicate names are allowed because names are labels, not identifiers.
- List returns at most 50 active memberships for the caller, ordered
  deterministically, with only circle ID, name, caller role, and update time.
  It never accepts an account ID or client-supplied membership scope.
- Rename is owner-only in 2A and uses an opaque circle ID only as a selector.
  A non-member or different-circle caller receives the same not-found response
  as an unknown circle so existence is not disclosed.
- Selecting a circle is client-local presentation state, resets to `All
  circles` when the selected membership disappears or the user signs out, and
  never proves authorization to the backend.
- A non-owner can leave their own active membership. An owner cannot leave
  while retaining ownership; 2A directs the sole owner to delete the circle,
  while ownership transfer remains in 2B.
- Only the owner can delete a circle. The client names the consequence, requires
  a deliberate confirmation, and allows cancellation before sending the
  command. The server transaction tombstones the circle, removes all active
  memberships, and erases the mutable circle name. There is no restore or
  physical-purge workflow in 2A; those policies remain with Feature 7B.
- Repeated create, leave, and delete requests are safe. A transaction failure
  leaves the prior circle and membership state intact; no partial deletion is
  presented as success.
- Create, rename, leave, delete, denial, and validation outcomes produce
  privacy-safe audit entries containing opaque identifiers and timestamps, not
  circle names, email addresses, tokens, or location data.
- Backend tests cover service rules, authenticated success, validation,
  idempotent retry, owner and last-owner rules, concurrency, audit atomicity,
  unknown/cross-circle denial, removed membership, revoked session, migration,
  safe logs, and the versioned OpenAPI contract.
- Android and iOS tests cover loading, empty, populated, selection, validation,
  offline, unavailable, leave/delete confirmation and cancellation, denied or
  stale membership, logout cleanup, large text, screen-reader labels, focus,
  non-colour meaning, and minimum touch targets.

## Proposed design

### Contract and persistence

Add a Flyway migration owned by the Circles module for `circle`,
`circle_membership`, and privacy-safe `audit_entry` records. Opaque UUIDs,
database constraints, active-state indexes, UTC timestamps, and foreign keys to
the identity account enforce the core model. Applied migrations will not be
edited.

The versioned local REST contract adds:

- `POST /api/v1/circles` to create idempotently;
- `GET /api/v1/circles` to list the caller's bounded memberships;
- `PATCH /api/v1/circles/{circleId}` to rename an owned circle;
- `DELETE /api/v1/circles/{circleId}/members/me` to leave; and
- `DELETE /api/v1/circles/{circleId}` to delete an owned circle.

Controllers remain thin. A Circles application service owns transactions and
domain rules; repositories remain private to that module. The Identity module
exposes a narrow public authenticated-account interface rather than allowing
Circles to read the identity repository. All responses use `Cache-Control:
no-store`, bounded DTOs, and non-enumerating safe errors.

Circle deletion is a transactional tombstone, not a cascading hard delete.
The tombstone retains only the minimum opaque ownership and lifecycle evidence
needed for idempotent retries and audit correlation. No deletion worker,
retention duration, or restoration promise is invented before Feature 7B.

### Android and iOS

Both native apps add the same Ocean Sky hierarchy using platform-native
components. Home retains the future `All circles` default and exposes an
accessible circle selector. Circle management is reached from Settings rather
than adding a fifth primary tab. The UI uses role and status text in addition
to colour, native confirmation surfaces, clear offline/error recovery, and no
map or member-location placeholder.

The selected-circle value is in-memory presentation state for 2A. It falls back
to `All circles` when stale and is cleared at logout. Circle lists are not
persisted to disk in this slice, so an offline cold start truthfully shows that
circles are unavailable rather than displaying unbounded stale relationship
data.

## Alternatives and trade-offs

- **Client-only circles:** rejected because they cannot enforce ownership,
  cross-circle denial, audit, or future consent boundaries.
- **Persist a server-side selected circle:** rejected because selection is a UI
  preference, not authority, and a global selection conflicts with multiple
  devices and the approved All-circles Home direction.
- **Use a client-supplied account or membership ID as scope:** rejected because
  it violates the server-owned authorization invariant.
- **Hard-delete rows immediately:** rejected because retries, audit evidence,
  and failure recovery become unreliable. A minimal tombstone avoids retaining
  the mutable name while preserving command safety.
- **Add invitations, administrators, or ownership transfer now:** rejected
  because they belong to 2B and would expand this feature's abuse and consent
  surface.
- **Persist an offline circle cache now:** deferred because encrypted cache
  lifecycle and stale-membership invalidation add risk before the local slice
  needs them. Truthful unavailable state is safer for 2A.

## Effects and safeguards

- **Privacy:** circle names and memberships reveal relationships. Responses are
  owner-scoped, non-cacheable, bounded, and absent from logs and analytics.
- **Consent:** joining a circle and location sharing remain separate. Creating
  or selecting a circle grants no sharing permission and collects no location.
- **Security:** authentication, active membership, role, and circle scope are
  checked server-side for every operation. Uniform not-found responses reduce
  enumeration; mutation rate limits and abuse-case tests cover scripted use.
- **Reliability:** database transactions, constraints, idempotent creation, and
  safe repeated destructive requests prevent partial or duplicate state.
- **Battery and data:** foreground bounded REST calls only; no polling,
  background execution, WebSocket, push, or location work is introduced.
- **Accessibility:** native controls, large text, screen-reader announcements,
  focus restoration after dialogs, 48 dp/44 pt targets, and non-colour status
  meaning are required on both platforms.
- **Cost:** local PostgreSQL/Redis and existing CI only. Spend remains ZAR 0;
  no AWS, provider, account, trial, or billable resource is created.

## Bounded work packages after approval

1. Contract, Circles threat model, schema, audit model, and domain tests.
2. Backend application service, repositories, authorization, REST endpoints,
   integration tests, safe logging, and OpenAPI verification.
3. Android repository/view-model/UI states and unit, accessibility, connected,
   lint, debug, and release verification.
4. iOS client/model/UI states and unit, accessibility, current-runtime, iOS
   17.5 boundary, Debug, and Release verification.
5. End-to-end negative-path review, documentation, roadmap evidence, and final
   repository guardrails.

Once approved, these packages proceed directly in dependency order without
additional routine approval requests. Any change to invitations, membership
administration, consent, location, providers, spending, or roadmap order stops
for a new scope decision.

## Decisions to sanity-check in the single approval

Approval confirms all of the following together:

1. circle selection is local UI context and never server-side authority;
2. 2A rename and delete are owner-only, and an owner cannot leave before the
   ownership-transfer behavior delivered by 2B;
3. the local bounds are 80 visible characters per name and 50 active circles
   per account;
4. delete immediately removes access and the mutable name while retaining a
   minimal tombstone and audit evidence, with restore/purge policy deferred to
   7B; and
5. the five work packages above are the complete approved implementation scope.

## Close-out evidence

The contract, Circles threat model, Flyway V4 schema, privacy-safe audit model,
backend application service, Android client, and iOS client are complete. The
Docker-backed backend suite passed 30 tests with no failures, errors, or skips,
and backend GitHub Actions run `48300056043` passed. Android passed 11 unit
tests, lint, debug and test APK assembly, and release assembly locally;
Android GitHub Actions run `48300055883` also passed. The disposable Pixel 8
AVD remained `offline` during its bounded startup window, so the connected UI
test remains unexecuted and is an explicit environment limitation rather than
a product pass.

The first current-runtime and iOS 17.5 CI execution compiled the app and passed
all 18 unit tests, including both circle-model tests. Its shared UI suite exposed
a stale pre-2A assertion that still expected Settings to be unavailable. Commit
`31b2474` corrected the regression test to verify the real signed-out
private-circle Settings state while Safety and History retain their truthful
unavailable assertions. GitHub Actions run `48303090327` then passed both the
current-runtime and actual iOS 17.5 simulator jobs, including UI tests and
evidence uploads.

Repository guardrails passed in runs `48300055900` and `48303090496`. Manual
VoiceOver speech, physical-device review, and the Android connected test remain
unverified. No invitation, membership administration, consent, location,
notification, provider, cloud resource, paid service, trial, or real-user data
was introduced. Feature 2B remains unproposed and unapproved.

