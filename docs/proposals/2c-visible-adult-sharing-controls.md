# Feature 2C proposal - visible adult sharing controls

**Status:** Complete - local MVP boundary
**Date:** 2026-12-14  
**Roadmap ID:** 2C

The user approved this complete bounded proposal on 14 December 2026.

## Implementation status

The versioned contract, Flyway V6 schema, Consent application boundary,
subject-owned REST controls, Circles application-service boundary, Android
Settings flow, and iOS Settings flow are implemented locally. The Docker-backed
backend suite passes all 38 tests. Android passes all 15 unit tests, lint, debug
and UI-test APK assembly, and release assembly. Contract parsing and repository
guardrails pass. The first iOS Actions run found a duplicate test-only
`@MainActor` annotation before execution; repair commit `dee0f43` removed it.
After the approved push, repository guardrails passed in run `49274709336`, and
both current-runtime and iOS 17.5 simulator verification passed in run
`49274709410`. Android connected execution, physical-device accessibility,
interactive TalkBack, and interactive VoiceOver remain unverified. Feature 2C
is complete within its local synthetic boundary; Feature 2D remains planned and
requires its own proposal and approval.

## User outcome and boundary

An authenticated adult member can see and control their own sharing choice for
each active private circle. They can keep sharing paused, choose approximate or
precise sharing, optionally set an expiry, see exactly which current circle
members form the audience, change precision, resume, or pause immediately.
Owners and administrators use the same subject-owned controls as every other
adult; their circle role never permits them to change another adult's grant.

This is the first local synthetic Consent-module slice. It persists and audits
the adult's server-owned sharing authorization but does not collect, upload,
store, transform, return, map, cache, or display a location. It does not request
Android or iOS location permission, start background work, open a WebSocket,
create a place alert, send a notification, add a provider or cloud resource,
or introduce child/dependent consent. Server-side coordinate approximation
remains gated by Feature 3A's ADR and is not simulated here.

Feature 2C also does not silently activate future collection. A saved grant is
necessary but not sufficient for Feature 3D: that later feature must present a
renewed, in-context first-use confirmation before requesting platform location
permission or uploading the first sample. This follows the PRD rule requiring
renewed confirmation for a material expansion in data use.

## Acceptance criteria

- Every route requires an authenticated, non-revoked session and resolves the
  caller's account server-side. The circle ID is a selector only. The Consent
  module verifies the caller's active membership through a public Circles
  application-service boundary on every read and mutation.
- The authenticated account is always the grant subject. No REST mutation
  accepts a subject account ID. Owners and administrators cannot view an
  editable control for another adult or mutate another adult's choice.
- One current sharing grant exists at most per subject and circle. Its state is
  `PAUSED` or `ACTIVE`. An active grant has precision `APPROXIMATE` or
  `PRECISE`; a paused grant has no active precision or expiry.
- The grant applies only to the ordinary `LIVE_LOCATION` purpose and the
  subject's current active circle membership. Membership is not consent, and a
  role change does not change the grant.
- The audience is a server-derived snapshot of the circle's current active
  adult members other than the subject when active sharing is confirmed. The
  client cannot submit or edit an account-ID list. The subject sees each
  included member's display name, verified email, and role, plus a count. An
  empty audience is shown truthfully and does not prevent the subject from
  preparing a choice.
- A member added after the grant is confirmed does not silently enter the
  audience. The read response identifies new eligible circle members as not
  included, and expanding to them requires the subject's explicit confirmation
  and a versioned mutation. A member who leaves or is removed stops qualifying
  immediately because every authorization decision intersects the snapshot
  with current active membership.
- A member can create or resume an active grant as approximate or precise,
  switch precision, and pause it. Increasing access from paused to active or
  from approximate to precise requires an explicit confirmation naming the
  current audience and expiry. Pausing and narrowing precision remain easy and
  take effect immediately.
- Active grants may be ongoing or timed. A timed expiry must be at least five
  minutes and no more than 30 days in the future. The API stores the expiry as
  a UTC instant and separately preserves the validated IANA timezone used when
  the member chose it. The apps initially offer one hour, eight hours, 24 hours,
  or ongoing; custom scheduling is excluded from 2C.
- Server time is authoritative. At `expires_at <= now`, reads and authorization
  decisions treat the grant as paused. Expiry clears active precision, advances
  the grant version, records a privacy-safe audit entry once, and never silently
  resumes. Resuming after expiry requires a new explicit mutation.
- Every mutation includes a client request UUID and expected grant version.
  The backend serializes changes, returns the original result for an exact
  request retry, and rejects a stale different request with a stable conflict
  response instead of overwriting a newer choice.
- The response includes current state, precision when active, expiry and IANA
  timezone when timed, monotonically increasing version, last-changed UTC time,
  the currently authorized audience, newly eligible members not yet included,
  and an explicit `locationCollectionActive: false` truth marker for this
  feature boundary.
- Consent commands and reads use `Cache-Control: no-store`. No Redis consent
  cache, mobile database, persistent relationship graph, or offline grant copy
  is introduced. Authorization decisions re-read PostgreSQL and active
  membership, making a successful pause or removal visible on the next call.
- Signing out, session loss, membership loss, or switching accounts clears the
  in-memory grant and audience. Offline cold start is unavailable rather than
  showing an editable or apparently current cached consent state.
- Grant view, activation/resume, precision change, pause, and expiry create
  privacy-safe audit evidence with opaque IDs, version, action, outcome, and UTC
  time. Audit entries, logs, metrics, errors, fixtures, and screenshots contain
  no circle name, audience name/email, token, request body, or coordinate.
- The versioned OpenAPI contract documents only implemented Consent routes,
  bounded DTOs, no-store behavior, request/version rules, and stable problem
  codes. No contract operation accepts or returns a coordinate.
- Backend tests cover authenticated success, initial grant, pause, resume,
  approximate/precise changes, ongoing and timed expiry boundaries, timezone
  validation, idempotent retry, stale-version conflict, subject-only mutation,
  owner/administrator non-override, unknown/cross-circle denial, inactive and
  removed membership, audience snapshot expansion, exclusion of newly joined
  members, session revocation, safe logs, privacy-safe audit, migration, rate
  limits, and the OpenAPI contract.
- Android and iOS tests cover signed-out, loading, paused, approximate, precise,
  timed, expired, empty-audience, offline, unavailable, stale-version,
  membership-lost, session-ended, and successful-change states; confirmation
  for expanded access; immediate pause and narrowing; account/logout cleanup;
  large text; screen-reader labels, values and announcements; focus order;
  non-colour meaning; and 48 dp/44 pt minimum targets.

## Proposed design

### Consent model and persistence

Add a new Flyway migration rather than modifying V5. The Consent module owns a
`sharing_grant` current-state table keyed by subject account and circle, with
state, precision, purpose, optional UTC expiry, optional expiry IANA timezone,
monotonic version, and creation/change timestamps. Database checks enforce the
valid combinations for paused, ongoing, and timed active grants.

A `sharing_grant_audience` table stores the opaque account IDs in the current
server-derived audience snapshot. Active authorization intersects this snapshot
with live circle membership; it never treats a stored audience row as proof of
membership. Pausing clears the current active audience. Activating, resuming,
or explicitly expanding the audience replaces it atomically with the then-
current eligible circle members.

An immutable `sharing_grant_change` record stores the subject, circle, client
request ID, expected and resulting versions, requested state/precision/expiry,
and UTC command time. Its subject/circle/request uniqueness provides durable
idempotency without reapplying an older command. It contains no audience names,
emails, or coordinates. The existing privacy-safe audit table gains Consent
actions and a grant target type; current grant, command evidence, and audit
success are written in one transaction.

Expiry is enforced on every Consent read, mutation, and authorization decision.
No scheduler is necessary while no location, notification, or other downstream
consumer exists. There is likewise no event to publish in 2C, so a transactional
outbox is not added prematurely. The first approved feature that needs durable
consent propagation must add a versioned outbox event in the same grant-change
transaction.

### Module boundaries and authorization

The Circles module exposes a small public application service that answers
whether an account is an active member and returns the bounded current adult
audience for a circle. Consent calls that interface and never a Circles
repository. Circles does not call a Consent repository when membership changes;
future access always requires both independently re-read states, so a removed
member cannot qualify even if historical grant evidence remains.

The Consent module exposes a public authorization service for later Location,
Places, Journeys, and Safety modules. Given subject, viewer, circle, purpose,
and server time, it returns only an allowed precision and grant version or a
  denial. Feature 2C tests this decision boundary without passing any location.
  It requires active subject membership, active viewer membership, the viewer
  in the confirmed audience snapshot, `LIVE_LOCATION` purpose, an active
  unexpired grant, and the stored precision.

The local REST surface is subject-owned and bounded:

- `GET /api/v1/circles/{circleId}/sharing-grant` returns the caller's normalized
  grant state and current audience; and
- `PUT /api/v1/circles/{circleId}/sharing-grant` applies one idempotent,
  version-checked pause, resume, precision, or expiry choice.

The initial GET returns a virtual paused version-zero state when no row exists,
so a member can understand the safe default before their first mutation. Both
routes return uniform circle-unavailable responses for unknown, deleted,
cross-circle, left, or removed membership.

### Audience and consent semantics

Feature 2C uses a server-derived whole-circle snapshot because that is the
existing roadmap and UI2 model: the subject chooses how they share with the
current adults in one private circle, while the UI names every included adult.
Per-person selection would add a new authorization matrix and confusing overlap
semantics before the all-circles viewer exists, so it is outside this feature.

The snapshot prevents membership growth from silently expanding consent. When
new adults join, the subject sees them separately as not included and may
confirm one whole-circle audience refresh. Departed or removed adults are
excluded immediately without requiring subject action. Role labels are shown
for clarity, but OWNER and ADMINISTRATOR receive no broader consent capability
than MEMBER.

`APPROXIMATE` records the subject's requested disclosure ceiling; it does not
claim that a coordinate has been transformed. Feature 3A must approve the
algorithm, and Feature 3D must apply it inside the Location module before any
coordinate leaves that module. `PRECISE` likewise authorizes a future precision
level but does not cause collection in 2C.

### Android and iOS

Both apps add a native sharing card to Settings for the selected active circle,
separate from member management. A paused card is the safe default. The card
shows the subject-owned state, current named audience, precision, and an expiry
with explicit timezone. It always states that this build is collecting no
location and requesting no location permission.

Activating or broadening sharing opens a native confirmation containing the
mode, current named audience, expiry, and any newly eligible members that will
be added by the change. New members remain visibly excluded until that
confirmation. Pause and approximate-narrowing actions are prominent and do not
require navigation through management screens. Platform-native pickers expose
only ongoing, one-hour, eight-hour, and 24-hour choices in 2C. State remains in
memory, is refetched after a mutation, and is cleared on logout, account change,
session loss, membership loss, or circle removal.

Ocean Sky semantic roles remain unchanged: active and paused states use text,
icons, and accessible values rather than colour alone; danger red is not used
for ordinary consent changes. Android uses Flow/Compose and iOS uses structured
concurrency/SwiftUI through protocol-backed repositories consistent with the
existing circle feature.

## Alternatives and trade-offs

- **Put grant columns on `circle_membership`:** rejected because membership and
  consent have different ownership, lifecycle, audit, and future consumers.
  Keeping Consent separate prevents an administrator or Circles repository from
  becoming an accidental consent authority.
- **Let managers configure grants for members:** rejected because it violates
  symmetric adult control and the product invariant against administrator
  override.
- **Accept a client-supplied audience list:** rejected because account IDs are
  selectors, stale lists can retain removed members, and clients must not define
  authorization. A server-derived whole-circle snapshot is smaller and safer.
- **Add per-person grants now:** rejected as a roadmap expansion that multiplies
  overlap, revocation, and UI complexity before a location viewer exists. A
  future approved amendment can add it if user research requires it.
- **Automatically include future circle members:** rejected because a new member
  is a material audience expansion. The server instead lists them as excluded
  until the subject explicitly confirms a refreshed snapshot.
- **Treat timed sharing as a fourth precision mode:** rejected because duration
  and disclosure precision are independent. Optional expiry on approximate or
  precise grants keeps the model explicit.
- **Allow arbitrary custom expiry immediately:** rejected to keep validation and
  mobile accessibility bounded. Four clear choices cover the first local slice;
  the API ceiling prevents accidental long-lived sharing.
- **Cache grant or audience state in Redis/mobile storage:** rejected because no
  live read needs the performance yet and stale consent is higher risk than a
  truthful unavailable state. Feature 2D will add and prove invalidation only
  when a real cache or live channel exists.
- **Publish outbox/WebSocket events now:** rejected because there is no consumer.
  Immutable command evidence and current-state versioning are sufficient until
  an approved downstream feature exists.
- **Request location permission to make the control feel complete:** rejected
  because 2C collects no location. Permission must be contextual to the first
  approved foreground-location feature.
- **Automatically honor 2C grants when 3D ships:** rejected as a material data-
  use expansion without renewed confirmation. 3D must add explicit first-use
  activation before collection.

## Effects and safeguards

- **Privacy:** circle relationships and consent choices are sensitive. Reads are
  subject- and circle-scoped, non-cacheable, bounded to 49 audience members,
  and excluded from logs, metrics labels, screenshots, and crash reports.
- **Consent:** the subject alone owns the choice; membership and management role
  never imply sharing. Pause, expiry, and narrowing are immediate, visible, and
  easy to reach. Future collection requires renewed confirmation.
- **Security:** server-derived subject and audience, active-membership checks,
  expected-version concurrency, idempotency, safe errors, rate limits, and
  negative authorization tests address forged subjects, override, replay,
  confused-deputy access, and stale clients.
- **Battery and data:** bounded foreground REST calls only. There is no location
  source, permission, polling, background work, live connection, or provider.
- **Reliability:** transactional current state, immutable command evidence,
  server time, lazy once-only expiry, and monotonically increasing versions make
  retry and multi-device conflicts explicit. Offline state fails closed.
- **Accessibility:** controls use native semantics, confirmation summaries,
  readable audience lists, announcements, logical focus, large-text reflow,
  non-colour status, and platform minimum targets.
- **Cost:** local PostgreSQL/Redis and existing no-charge CI only. Spend remains
  ZAR 0; no account, provider, cloud resource, paid service, or trial is created.

## Bounded work packages after approval

1. Contract, Consent threat model, Flyway migration, Circles public membership
   boundary, grant/version/expiry rules, authorization interface, and domain
   tests.
2. Backend subject-owned read/mutation routes, idempotency, concurrency,
   privacy-safe audit, rate limits, integration/negative/safe-log tests, and
   OpenAPI behavior.
3. Android Consent repository/model, Settings sharing card, audience and expiry
   presentation, confirmations, cleanup, unit/accessibility/connected/lint/
   debug/release verification.
4. iOS Consent service/model, Settings sharing card, audience and expiry
   presentation, confirmations, cleanup, unit/accessibility/current-runtime/
   iOS 17.5/Debug/Release verification.
5. End-to-end grant/pause/resume/expiry/role-non-override verification,
   documentation, roadmap evidence, and final repository guardrails.

Once approved, these packages proceed directly in dependency order without
additional routine approval requests. Per-person audiences, child/dependent
consent, location permission or collection, the approximation algorithm,
history consent, caches, WebSockets, notifications, providers, cloud resources,
spending, or a roadmap-order change stop for a new scope decision.

## Decisions to sanity-check in the single approval

Approval confirms all of the following together:

1. 2C creates one subject-owned `LIVE_LOCATION` grant per circle, with a
   server-derived snapshot of the current whole-circle adult audience rather
   than per-person grants;
2. approximate and precise are disclosure choices, while duration is optional
   and limited to ongoing, one hour, eight hours, or 24 hours in the apps, with
   a server validation range of five minutes to 30 days;
3. newly joined adults remain excluded until the subject explicitly confirms a
   refreshed whole-circle audience snapshot, while removed adults lose future
   eligibility immediately;
4. no location is collected or permission requested, and Feature 3D must obtain
   renewed first-use confirmation before any existing 2C grant can accompany
   collection; and
5. the five work packages above are the complete approved implementation scope.
