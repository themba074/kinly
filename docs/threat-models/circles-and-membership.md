# Circles and membership threat model

**Status:** Features 2A-2B implementation baseline
**Last reviewed:** 9 December 2026

## Scope and assets

This baseline covers the local private-circle lifecycle plus adult invitation,
membership, role, removal, and ownership-transfer behavior. Circle names,
verified recipient email, invitation state, and memberships reveal relationships
even though Feature 2B stores no location, consent grant, notification delivery,
or child/dependent data.

Assets are authenticated account identity, active membership and role state,
private circle names, canonical intended-recipient email, hashed invitation
secrets, lifecycle timestamps, and privacy-safe audit evidence.
Client-supplied circle IDs and locally selected circles are selectors only.

## Threats and controls

| Threat | Required control and evidence |
|---|---|
| Cross-circle enumeration or mutation | Resolve the account from the verified non-revoked session, query membership and role server-side, return the same not-found response for unknown and unauthorised circles, and test another account against list, rename, leave, and delete. |
| Forged selected-circle or account state | Never accept an account ID and never treat the client's selected circle as authorization. Every operation re-reads active membership. |
| Duplicate creation after retry | Require a UUID client request ID, serialize creation per account, and enforce a database uniqueness constraint. |
| Owner abandons a circle | Reject owner leave until a separately authorised ownership transfer exists; deletion requires a distinct confirmed command. |
| Accidental or partial deletion | Confirm in each client, update circle and memberships in one transaction, erase the mutable name, retain a minimal tombstone for retry/audit correlation, and test rollback behavior. |
| Stale access after leave/delete | Active reads join active circle and membership state. The client clears stale selection and in-memory lists on logout or membership loss. |
| Relationship data in logs or metrics | Denylist circle names, emails, tokens, and request bodies; audit only opaque IDs, action, outcome, and UTC time; inspect test output and fixtures. |
| Scripted creation or mutation abuse | Bound names and active memberships, apply authenticated mutation rate limits, use safe errors, and monitor aggregate denial/rate-limit counts without identifying labels. |
| Coercive or deceptive sharing claims | State that circle membership does not enable location sharing. Feature 2A requests no location permission and displays no member location. |
| Invitation interception | Generate at least 256 random bits, store only a SHA-256 hash, return the raw secret once through a masked copy control, bind review/acceptance to the authenticated account's verified email, expire after seven days, and never log, persist on mobile, analyse, fixture, or screenshot the raw secret. |
| Recipient or account enumeration | Accept a verified email without revealing whether an account exists; use uniform invitation-unavailable and circle-not-found responses; scope manager lists to active circle roles. |
| Invitation replay or duplicate acceptance | Require client request IDs, lock the invitation, atomically consume it with membership activation, return success only for the same acceptance retry, and reject a different request or account. |
| Privilege escalation by administrator | Permit administrators to invite/cancel and remove ordinary members only. Keep administrator promotion/demotion/removal and ownership transfer owner-only and prove forbidden routes with negative tests. |
| Zero or multiple owners | Keep a partial unique active-owner index, lock the circle and both membership rows, and atomically demote the old owner, promote the target, and update circle ownership. Test concurrency and exactly one owner after transfer. |
| Stale access after removal | End membership synchronously before returning success and re-read active membership on every circle route. Clear mobile selection and in-memory relationship state after mutation or denial. No relationship cache or live channel exists yet. |
| Clipboard leakage | Never render the secret as text. Mark Android clipboard content sensitive; use an iOS local-only clipboard item with a short expiry and warn that clipboard handling is outside Kinly after the explicit copy action. |
| Scripted invitation abuse | Limit a circle to 50 active members and 50 pending invitations, apply the authenticated mutation rate limit, bound all reads, and keep aggregate denial/rate signals free of email or circle labels. |

## Deferred threats

Consent coercion and sharing visibility are addressed by the Feature 2C
baseline in `consent-and-sharing.md`. Concurrent grant/membership revocation,
relationship caches, and live-channel re-authorization belong to Feature 2D.
Provider delivery, recall, and delivery-status truth belong to the
Notifications phase. Physical purge/retention of terminal invitation evidence
belongs to 7B. These systems do not exist in 2B and must not be inferred from
the local invitation UI.
