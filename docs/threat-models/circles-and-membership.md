# Circles and membership threat model

**Status:** Feature 2A implementation baseline  
**Last reviewed:** 9 December 2026

## Scope and assets

This baseline covers the local private-circle lifecycle: create, list, select,
rename, leave, and delete. Circle names and memberships reveal relationships
even though Feature 2A stores no location, consent grant, invitation, or
notification data.

Assets are authenticated account identity, active membership and role state,
private circle names, lifecycle timestamps, and privacy-safe audit evidence.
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

## Deferred threats

Invitation interception, administrator privilege changes, ownership transfer,
member removal, and invitation replay belong to Feature 2B. Consent coercion,
sharing visibility, and revocation races belong to Features 2C and 2D. Cache
and live-location revocation are not present in 2A and must be re-evaluated
before those systems exist.
