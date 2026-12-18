# Location retention threat model

**Status:** Feature 3B policy baseline
**Last reviewed:** 14 December 2026

The approved policy retains location history for 30 days from server receipt,
permits a maximum 35-day backup residual window, and allows only explicit,
time-bounded legal or safety holds. No location is ingested by this policy-only
slice.

| Threat | Control | Evidence required before storage |
|---|---|---|
| History retained indefinitely | 30-day policy deadline; latest projection inherits source expiry | Expiry unit/integration tests |
| Backup resurrects deleted data | 35-day maximum; restore filters before service start | Restore drill and cutoff report |
| Client bypasses deletion | Server-owned idempotent deletion workflow | Authenticated success and denial tests |
| Cache/export/derivative leaks after deletion | Earliest applicable deadline propagates to all derived artifacts | Cross-store deletion evidence |
| Legal hold becomes permanent | Opaque case, owner, purpose, start, mandatory expiry, renewal review | Hold expiry and audit tests |
| Audit trail exposes movement | Opaque identifiers and outcomes only; no coordinates or request bodies | Safe-log/audit inspection |

Feature 3D and the later history slice must add the executable tests, runbook,
metrics, and user-facing retention/deletion states before any real location is
stored.

Feature 3D's foreground-only backend slice adds a latest sample table and
server-authorized read/write paths. It stores no history, uses no provider, and
returns `no-store` responses with source timestamps, accuracy-derived
uncertainty, and a stale flag. The location authorization matrix and mobile
permission/lifecycle evidence remain open until the native packages complete.

Feature 3E adds a bounded durable batch table. Requests are capped at 100
samples, use a unique subject/circle/sample key for retry-safe deduplication,
validate schema and coordinates, and recheck consent before insertion. Batch
responses expose outcomes only; native queues must clear on logout or revoked
access and later history work must apply the approved retention workflow.
