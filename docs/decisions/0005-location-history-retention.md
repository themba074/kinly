# ADR 0005: Location-history retention and backup expiry

**Status:** Accepted for Feature 3B local MVP boundary
**Date:** 2026-12-14

## Context

The PRD requires minimised location history, verifiable deletion, documented
backup expiry, and legal/privacy review before choosing a default. The local MVP
does not yet ingest location; this ADR establishes the policy that Feature 3D
and later history work must enforce.

## Decision

The default retention period for stored location history is **30 days**, measured
from the sample's server-received UTC instant. The policy applies to precise
samples and derived history unless a shorter purpose-specific deadline is
approved. `latest_location` is not an indefinite exception: it expires when its
source sample expires or when consent, deletion, or account policy requires
earlier removal.

Backups may retain expired/deleted data for a maximum **35-day residual window**
from the original sample deadline. Restore processing must filter rows past
their policy deadline before the restored database becomes readable. No backup
may extend a legal/safety hold or revive a deleted record beyond its authorised
hold expiry.

Legal or safety holds are allowed only with an explicit opaque case reference,
documented purpose, owner, start time, and mandatory expiry. Holds are not
indefinite retention and require a new review before expiry; a hold cannot be
used to broaden viewer authorization or expose raw coordinates in audit logs.

Exports, caches, approximate derivatives, and materialized projections inherit
the earliest applicable subject deletion deadline. Audit evidence retains only
opaque identifiers, policy version, action, outcome, timestamps, and hold
metadata; it never retains raw coordinates or request bodies.

## Enforcement and recovery

The Location module owns policy evaluation and deletion orchestration. Expiry
and deletion are idempotent, bounded-batch operations with metrics for eligible,
deleted, failed, and restored-filtered counts. A deletion record proves outcome
without preserving the deleted point. A restore runbook records the backup
cutoff, applies policy filtering before service start, and verifies that no
expired sample is queryable.

The 30-day and 35-day values are configuration/policy data, not client input.
Changing either requires a reviewed ADR amendment and a migration/verification
plan. This ADR does not create a database migration, retention job, location
endpoint, cloud backup, or mobile permission path.

## Consequences

The policy limits movement-history exposure while providing a practical backup
rotation margin. It requires product copy showing the 30-day rule, operational
alerts for failed expiry/deletion work, and legal/privacy review evidence for
the adult-only pilot. The zero-spend and local-only boundaries remain intact.
