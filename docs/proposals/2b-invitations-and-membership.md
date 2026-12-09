# Feature 2B proposal - invitations and membership management

**Status:** Complete
**Date:** 2026-12-09  
**Roadmap ID:** 2B

The user approved this complete bounded proposal on 9 December 2026.

## User outcome and boundary

An authenticated adult who owns or administers a private circle can invite a
specific adult, see and cancel pending invitations, and manage permitted member
roles. The intended recipient can review who invited them, the circle they
would join, the invitation expiry, and the fact that joining does not enable
location sharing before accepting or declining. Active members can see the
circle's adult membership and roles. A member can leave, a permitted manager
can remove a member, and the owner can transfer ownership without leaving the
circle unmanaged.

This is a local, synthetic Circles-module slice. It does not send email, SMS,
push, or any other notification; provision a provider; create a cloud resource;
invite a child or dependent profile; collect consent; enable location sharing;
show location or device diagnostics; persist a mobile relationship cache; or
implement the concurrent cache/WebSocket revocation hardening reserved for 2D.
The inviter receives a one-time local invitation secret through a masked copy
control and chooses how to give it to the intended adult outside Kinly. Kinly
does not claim that the invitation was delivered or read.

## Acceptance criteria

- Every operation requires an authenticated, non-revoked session. Circle IDs,
  account IDs, membership IDs, invitation IDs, and local selection are selectors
  only; the server re-resolves the caller, circle, active membership, and role.
- The owner and an active administrator can create invitations. The request
  names one verified-email recipient and carries a client request ID. The
  server canonicalises the address for matching, never discloses whether an
  account already exists, generates at least 256 bits of randomness, stores
  only the secret hash, and returns the raw secret once.
- An invitation expires seven days after creation. One active circle may have
  at most 50 active members and 50 pending invitations. A recipient cannot be
  invited while already active or while an unexpired invitation for the same
  circle and canonical address exists. Safe generic responses prevent account
  and invitation enumeration.
- Invitation creation is idempotent for the same actor, circle, and request ID.
  Retrying the same request returns the original invitation metadata but never
  returns the raw secret again; the client clearly states that a lost secret
  requires cancellation and a new invitation.
- The signed-in recipient submits the secret to review the invitation. The
  server hashes it, verifies the invitation is pending and unexpired, and binds
  it to the caller's server-owned verified email before returning circle name,
  inviter display name, proposed `MEMBER` role, and expiry. It returns no member
  list or other circle data before acceptance.
- Acceptance requires a separate deliberate action and client request ID. It
  atomically consumes the invitation and creates or reactivates one `MEMBER`
  membership. A retry with the same request ID returns the accepted result;
  replay with a different request or account fails safely. Acceptance never
  creates a sharing grant, requests location permission, or enables location.
- The intended recipient may decline a pending invitation; the owner or an
  active administrator may cancel it. Decline, cancel, expiry, and acceptance
  are terminal. Reads derive expiry from server UTC time so an expired secret
  cannot be revived by a client clock or stale UI.
- Active circle members can list at most 50 active memberships with display
  name, verified email, role, and joined time. Only the owner or an active
  administrator can list pending invitation status; raw secrets are never
  returned by a list operation.
- An administrator may invite and remove an ordinary `MEMBER`. Only the owner
  may promote a member to `ADMINISTRATOR`, demote an administrator to `MEMBER`,
  remove an administrator, or transfer ownership. Administrators cannot change
  the owner, another administrator, or themselves through a management route.
- Ownership transfer targets one active adult member or administrator and is
  atomic: the target becomes the sole `OWNER` and the former owner becomes an
  `ADMINISTRATOR`. The circle always has exactly one owner and at least one
  management-capable membership. The existing owner-leave rule then permits
  the former owner to leave after transfer.
- A member can leave only their own membership. A permitted removal immediately
  changes the target membership to `REMOVED`; all subsequent circle reads and
  mutations re-read active membership and fail. Repeated leave/removal is safe,
  and transaction failure preserves the prior membership and role state.
- Each client clears a selected circle and visible member/invitation state when
  membership disappears, the session ends, or the user signs out. Because 2B
  adds no persistent circle cache or live channel, offline cold start remains a
  truthful unavailable state rather than displaying stale relationship data.
- Create, review, accept, decline, cancel, expire, role change, ownership
  transfer, leave, remove, success, denial, and validation outcomes produce
  privacy-safe audit entries containing opaque IDs and UTC time, never raw
  invitation secrets, circle names, email addresses, tokens, or location.
- Backend tests cover authenticated success, validation, expiry boundary,
  duplicate and replay attempts, request idempotency, wrong-recipient denial,
  unknown/cross-circle denial, role escalation, member/admin removal rules,
  exactly-one-owner and final-manager invariants, concurrent accept/transfer/
  removal, immediate access loss, rollback, migration, safe logs, rate limits,
  and the versioned OpenAPI contract.
- Android and iOS tests cover masked invitation copy, pending/expired/accepted/
  declined/cancelled states, review before acceptance, explicit no-sharing copy,
  member and role lists, permitted and forbidden controls, removal/leave/transfer
  confirmations, stale membership, offline/unavailable/session-ended states,
  logout cleanup, large text, screen-reader labels and announcements, focus,
  non-colour meaning, and minimum touch targets.

## Proposed design

### Contract, persistence, and module boundaries

Add a new Flyway migration rather than editing V4. It extends the Circles-owned
model with an invitation table containing an opaque UUID, circle and inviter
references, canonical intended-recipient email, SHA-256 secret hash, lifecycle
state, client request IDs, expiry, and UTC lifecycle timestamps. It adds the
constraints and indexes needed for one active membership per account, exactly
one owner, bounded pending lookup, recipient lookup, and safe idempotent retry.
Existing ended membership rows are reactivated rather than duplicated.

The Circles module continues to resolve authenticated account details through
the Identity module's public application-service interface. It does not read the
Identity repository directly. Canonical email matching happens server-side
against the authenticated account's verified email. Invitation and membership
repositories remain private to Circles; controllers remain thin; commands and
audit records share the business transaction where success must be atomic.

The versioned local REST contract will add bounded operations for:

- circle member and manager-only invitation-status reads;
- invitation creation and manager cancellation;
- recipient review, acceptance, and decline by one-time secret;
- member removal and owner-controlled role changes;
- atomic ownership transfer; and
- the existing leave operation with ownership transfer now available.

Exact paths and DTO names will follow the current `/api/v1/circles` contract.
All relationship responses use `Cache-Control: no-store`, bounded DTOs, stable
problem codes, and uniform not-found/unavailable responses where specificity
would disclose circle, account, or invitation existence. Invitation mutations
use client request IDs and the existing authenticated mutation-rate-limit
boundary will be extended with stricter invitation limits.

### Invitation lifecycle

The server creates a cryptographically random secret and stores only its hash.
The raw secret is returned only in the first successful create response. Mobile
clients keep it in memory long enough to offer a masked, user-triggered copy
action; they do not render it in screenshots, persist it, log it, analyse it, or
place it in crash reports. Android marks copied content sensitive. iOS uses a
user-triggered copy action and warns that clipboard contents are outside Kinly's
control. Losing the secret requires cancellation and reissue.

The recipient enters or pastes the secret after signing in. Review is read-only
and exposes only the minimum invitation context. Acceptance locks the invitation
and target membership, rechecks expiry and capacity, consumes the invitation,
and activates membership in one transaction. Terminal states retain only the
minimum invitation and audit evidence needed for replay resistance and future
retention work; physical purge and restoration remain reserved for 7B.

No scheduled expiry worker is needed in this local slice. Every invitation read
and mutation treats `expires_at <= now()` as expired and records the transition
when the row is next touched. This preserves correct access semantics without
adding background infrastructure or a false delivery claim.

### Roles, removal, and ownership transfer

Role policy is explicit and server-owned. Owner-only actions are administrator
promotion/demotion, administrator removal, and ownership transfer. Owners and
administrators may invite, cancel invitations, and remove ordinary members.
Self-removal always uses the existing leave command. Transfer locks the circle
and both membership rows, changes the target to `OWNER`, changes the former
owner to `ADMINISTRATOR`, and updates the circle owner in one transaction. A
database invariant and concurrency tests preserve one owner and prevent a last
manager race.

Removal synchronously ends membership before success is returned. All existing
and new circle operations already resolve active membership from PostgreSQL, so
future access fails immediately without trusting client state. The apps remove
stale data after the command or a denied refresh. There is no Redis relationship
cache, WebSocket subscription, location grant, or downstream module to
invalidate in 2B; 2D will harden those paths once they exist.

### Android and iOS

Both native apps extend Settings-based circle management rather than adding a
new primary tab. Managers see members, roles, pending invitation status, and
only the controls their server-returned role permits. Recipients get a focused
invitation review flow before acceptance. Destructive or privilege-changing
actions name the consequence and require confirmation. Membership and sharing
remain visually and verbally separate throughout.

Member and invitation data remain in memory. Offline and cold-start states do
not display an unbounded stale relationship graph. Platform-native copy,
confirmation, focus, large-text, and screen-reader behavior preserve the Ocean
Sky hierarchy while respecting Android and iOS conventions.

## Alternatives and trade-offs

- **Send real email, SMS, or push now:** rejected because no provider or cloud
  delivery is approved and delivery claims would be false. The local secret
  keeps 2B testable without spending or provider state.
- **Invite by account ID or client-confirmed account existence:** rejected
  because it enables enumeration and makes a client identifier proof of access.
  The server binds acceptance to the authenticated verified email.
- **Store or repeatedly return the raw secret:** rejected because database,
  logs, list responses, support captures, or screenshots could leak a reusable
  invitation. Hash-at-rest plus one-time return narrows exposure.
- **Use an unbound bearer secret:** rejected because theft alone would permit
  joining. Both the secret and intended verified email must match.
- **Let administrators manage other administrators or ownership:** rejected
  because one compromised administrator could seize or disable the circle.
  Those privilege changes remain owner-only.
- **Transfer ownership by swapping a mutable role in separate requests:**
  rejected because failures and races could leave zero or multiple owners. One
  locked transaction changes both roles and the circle owner.
- **Persist relationship data for offline display now:** deferred because stale
  removal and encrypted-cache lifecycle require the 2D hardening boundary.
  Truthful unavailable state is safer for 2B.
- **Add a background expiry worker or transactional outbox now:** rejected
  because server-time validation already makes expired invitations unusable and
  there is no approved downstream consumer. Durable events will be added with
  the first feature that requires asynchronous propagation.

## Effects and safeguards

- **Privacy:** verified emails, circle relationships, roles, and invitation
  state are sensitive. Access is circle- and recipient-scoped, responses are
  bounded and non-cacheable, and raw secrets and relationship labels stay out
  of logs, analytics, fixtures, screenshots, and crash reports.
- **Consent:** accepting membership does not create a sharing grant, enable
  location, or authorize an administrator to override an adult. The review and
  success states repeat that separation.
- **Security:** recipient binding, secret hashing, expiry, replay protection,
  role checks, rate limits, uniform failures, transactional transfer/removal,
  and negative authorization tests address interception, enumeration, takeover,
  privilege escalation, and stale access.
- **Reliability:** idempotent commands, row locks, database constraints, UTC
  expiry, bounded lists, and atomic audit records avoid duplicate membership,
  partial transfer, and ambiguous retries. No delivery guarantee is claimed.
- **Battery and data:** user-initiated bounded REST calls only. There is no
  polling, background execution, WebSocket, push, or location work.
- **Accessibility:** native controls, role text in addition to colour, explicit
  confirmation and result announcements, focus restoration, large text, and
  48 dp/44 pt targets are required on both platforms.
- **Cost:** local PostgreSQL/Redis and existing no-charge CI only. Spend remains
  ZAR 0; no account, provider, cloud resource, paid service, or billable trial
  is created.

## Bounded work packages after approval

1. Contract, invitation/membership threat-model extension, Flyway migration,
   role policy, secret lifecycle, and domain tests.
2. Backend invitation, membership, role, transfer, authorization, audit,
   rate-limit, integration, safe-log, and OpenAPI behavior.
3. Android repository, model, Settings and invitation-review UI, confirmations,
   unit/accessibility/connected/lint/debug/release verification.
4. iOS service, model, Settings and invitation-review UI, confirmations,
   unit/accessibility/current-runtime/iOS 17.5/Debug/Release verification.
5. End-to-end replay, cross-circle, stale-access, privacy review, documentation,
   roadmap evidence, and final repository guardrails.

Once approved, these packages proceed directly in dependency order without
additional routine approval requests. A change to child/dependent profiles,
sharing consent, location, notifications, external delivery, provider or cloud
resources, spending, retention/purge policy, or roadmap order stops for a new
scope decision.

## Decisions to sanity-check in the single approval

Approval confirms all of the following together:

1. the local MVP uses a one-time, manually conveyed invitation secret and makes
   no delivery claim until a provider feature is separately approved;
2. invitations are bound to the recipient's server-verified email, expire after
   seven days, and are limited to 50 pending invitations and 50 active members
   per circle;
3. owners and administrators may invite, cancel, and remove ordinary members,
   while only the owner may change administrator roles, remove an administrator,
   or transfer ownership;
4. ownership transfer makes the target owner and the former owner an
   administrator atomically, preserving exactly one owner and a manager; and
5. the five work packages above are the complete approved implementation scope.

## Close-out evidence

The versioned contract, Flyway V5 schema, extended Circles threat model,
recipient-bound invitation lifecycle, role policy, immediate removal, atomic
ownership transfer, Android client/UI, and iOS client/UI are complete. The
Docker-backed backend suite passes 33 tests with no failures or errors,
including migration, contract, recipient binding, wrong-recipient and
cross-role denial, retry/replay, expiry, cancellation, transfer, exactly one
owner, and immediate access-loss coverage. Backend CI passed in run
`48345414447`; repository guardrails passed in run `48345414412`.

Android passes 12 unit tests, lint, debug APK assembly, UI-test APK assembly,
and release assembly. No device or emulator is attached, so the connected UI
suite has not executed; this remains an environment limitation rather than a
product pass. Repository formatting, secret, safe-log, and local-isolation
checks pass, and the OpenAPI JSON parses successfully.

Android Actions run `48345414460` initially encountered Maven Central HTTP 429
responses during dependency resolution. Attempt 2 reran the unchanged commit
and passed the full Android verification step. Both jobs in iOS Actions run
`48345414638` passed on the current runtime and actual iOS 17.5 simulator,
including unit/UI tests, masked secret handling, Debug/Release builds, release
privacy guards, and retained UI evidence.

Manual Android and iOS physical-device review, interactive VoiceOver speech,
and Android connected UI execution remain unverified. No email, SMS, push,
provider, cloud resource, consent grant, location, persistent relationship
cache, real account, or spend was introduced.
