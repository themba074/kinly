# Kinly backend

This is the Java/Spring Boot foundation for Kinly's modular monolith. The
current local synthetic slice includes authenticated `GET /api/v1/me` and
`/api/v1/devices` registration, bounded listing, and owned-device revocation.
It also includes the local Feature 2A private-circle lifecycle under
`/api/v1/circles`. Managed sign-in and push providers have not been configured
or verified, and there is no real-user, consent, location, or notification
feature.

## Prerequisites

- JDK 21
- Docker Desktop with Linux containers

A global Gradle installation is not required; use the checked-in wrapper.

## Run locally

From the repository root:

```powershell
docker compose up -d postgres redis
cd backend
.\gradlew.bat run
```

The local services are:

- liveness: <http://localhost:8080/actuator/health/liveness>
- readiness: <http://localhost:8080/actuator/health/readiness>
- PostgreSQL/PostGIS: `127.0.0.1:5433`
- Redis: `127.0.0.1:6380`

`/api/v1/me` fails closed until an approved identity provider configuration
is supplied. The local tests provide test-only identities; the default running
app does not accept them. A valid access token must be signed by the
configured issuer, issued to an allowed public app client, have
`token_use=access`, include `openid email` scopes, and be unexpired. The
backend calls userInfo for a matching subject and verified email on every
read. The response contains only the internal account ID, verified email, and
optional display name, with `Cache-Control: no-store`.

`POST /api/v1/devices` idempotently registers or refreshes an installation for
the authenticated internal account. `GET /api/v1/devices` returns only bounded
platform, app-version, timestamp, and revocation metadata for that account.
`DELETE /api/v1/devices/{deviceId}` revokes the current or another device owned
by the caller and is safe to retry. Unknown and other-account device IDs return
the same not-found error. Installation IDs, session keys, and opaque push-token
references are server-side values and are never returned by the bounded view.
Revoked sessions fail future authenticated reads.

`POST /api/v1/circles` creates an owner-scoped private circle idempotently from
a client request UUID. `GET /api/v1/circles` lists at most 50 active
memberships for the authenticated account. Owners can rename or delete their
circle; non-owners can leave their own membership. Owners cannot leave before
the separately planned ownership-transfer behavior. Unknown and unauthorised
circle IDs return the same not-found response. Delete removes active access and
the mutable name in one transaction while retaining a minimal tombstone and
privacy-safe audit evidence. Circle names, account emails, tokens, and request
bodies are not written to audit records or safe errors. Selection is client UI
state and never backend authorization.

The following settings are for a separately approved provider configuration:

- `KINLY_IDENTITY_ISSUER`: exact HTTPS issuer;
- `KINLY_IDENTITY_JWKS_URI`: HTTPS signing-key endpoint;
- `KINLY_IDENTITY_CLIENT_IDS`: comma-separated allowed public mobile client IDs;
- `KINLY_IDENTITY_USERINFO_URI`: HTTPS userInfo endpoint.

The endpoint uses a 60-request-per-minute limit by remote address in Redis.
It returns `503` if rate-limit state cannot be checked. A future deployment
must set its trusted proxy boundary before treating the remote address as the
public client address.

Circle mutations use a separate 30-request-per-minute Redis limit keyed by a
digest of the connection and credential context. Mutations fail closed with a
safe `503` when the limit state is unavailable; raw credentials never enter
the key or response.

Feature 2B extends the local Circles module with seven-day, recipient-bound
invitations; bounded member and invitation reads; role changes; immediate
member removal; and atomic ownership transfer. Invitation secrets use at least
256 random bits, are stored only as SHA-256 hashes, and are returned only on
the first successful creation. Acceptance requires both the secret and the
authenticated account's matching verified email. Membership never creates a
sharing grant or authorizes location access. There is no email, SMS, push,
provider delivery, persistent relationship cache, WebSocket, or location data.

Feature 2C adds subject-owned `GET` and `PUT`
`/api/v1/circles/{circleId}/sharing-grant` controls in the Consent module. An
active adult member can keep sharing paused, confirm a server-derived current
adult audience, choose approximate or precise future disclosure, and use an
ongoing or bounded UTC expiry with its IANA presentation timezone. Every read
and authorization decision rechecks active membership; newly joined members
remain excluded until the subject confirms again, while removed members cease
to qualify immediately. Responses are `no-store` and explicitly report
`locationCollectionActive: false`. No coordinate, location permission, cache,
live channel, notification, provider, or cloud resource is introduced.

Feature 2D hardens the Consent boundary by locking the current grant row before
authorization or expiry normalization and re-reading active membership in the
same transaction. Pause, expiry, removal, stale-version retry, and
cross-circle decisions therefore fail closed in their authoritative database
order. No Redis authorization cache is added; PostgreSQL remains authoritative
until a measured downstream consumer requires bounded derived state.

Feature 3A defines the server-owned approximation contract without wiring a
location endpoint or collecting coordinates. `ServerApproximationTransform`
uses a deterministic 1,000-metre Web Mercator grid, returns the cell centre and
an uncertainty radius that includes source accuracy, and rejects invalid or
unsafe coordinates. Authorization must precede this transform; Feature 3D owns
the endpoint, ingestion, freshness, and native presentation integration.

Feature 3D adds foreground-only `POST /api/v1/circles/{circleId}/location-samples`
and authorized latest reads at
`GET /api/v1/circles/{circleId}/members/{subjectId}/location`. The first slice
stores only one latest sample per subject/circle, rejects invalid or future
coordinates, deduplicates client sample IDs, ignores older samples, rechecks
Consent/Circles authorization, and returns no-store freshness/uncertainty
metadata. Approximate reads use the server transform; paused, expired, revoked,
removed, and cross-circle access fails closed. No history, background work,
provider, map, or mobile permission path is included yet.

Feature 3E adds `POST /api/v1/circles/{circleId}/location-samples:batch` for
temporarily offline clients. Requests contain 1-100 schema-versioned samples;
the server rechecks consent and membership, deduplicates each item by
subject/circle/sample ID, and returns per-item `ACCEPTED`, `DUPLICATE`, or
`STALE` outcomes. Native queue and retry lifecycle work is the next package.

The approved 3F live-update contract now defines versioned subscription, update,
and stream-state values in `LiveLocationContracts`. These values are contract
The current server package adds an authenticated, no-store subscription snapshot
at `GET /api/v1/live-location-subscriptions?protocolVersion=1`. It enumerates
the viewer's active circles, calls Consent authorization for each subject,
deduplicates overlapping subjects, applies server approximation, and caps each
circle at 50 candidates. Persistent WebSocket transport and cursor replay are
not implemented yet.

The credentials in `compose.yaml` are fixed local-development values, not
production secrets. Production configuration must use AWS Secrets Manager or
another approved secret source.

Stop the services without deleting local data:

```powershell
docker compose down
```

Do not add `--volumes` unless you intentionally want to delete local database
and Redis data.

## Recover the local environment

The local environment is disposable: source control, Gradle locks, Compose,
and Flyway migrations are the recovery source. Stop the backend, run
`docker compose down`, then start PostgreSQL and Redis again with the command
above. Run `./gradlew.bat test` from `backend/` to verify migrations, health,
and service connectivity. Deleting Compose volumes destroys local data and
requires the explicit destructive-action approval described in `AGENTS.md`.

## Test

Docker must be running because the integration test uses disposable PostGIS and
Redis containers:

```powershell
cd backend
.\gradlew.bat test
```

Test reports are written below `backend/build/reports/tests/test/` and are not
committed.

## Configuration

Local defaults can be overridden without committing an `.env` file:

- `KINLY_DATABASE_URL`
- `KINLY_DATABASE_USER`
- `KINLY_DATABASE_PASSWORD`
- `KINLY_REDIS_HOST`
- `KINLY_REDIS_PORT`

Health responses intentionally omit component details and credentials.

