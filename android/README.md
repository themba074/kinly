# Kinly Android

The native Kotlin/Compose shell shows a non-sensitive backend readiness state.
Debug builds also include the synthetic Ocean Sky UI showcase; it performs no
product, location, notification, or safety action.

Feature 3E adds a bounded foreground sample queue. Samples remain locally
pending when upload is offline, are removed after an accepted upload, and can be
cleared on logout or revoked access. The queue stores sample IDs and timestamps
without logging coordinates.

## Prerequisites

- JDK 17 or newer;
- Android SDK Platform 36 and Build Tools 35.0.0; and
- the backend and local services described in `../backend/README.md` when
  testing the available state.

The approved minimum Android version is API 26. The support policy and required
physical-device matrix are recorded in
`../docs/decisions/0001-supported-platforms-and-device-matrix.md`.

## Build and test

From `android/` on Windows:

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
```

Run connected Compose tests when an emulator or device is available:

```powershell
.\gradlew.bat connectedDebugAndroidTest --no-configuration-cache
```

The test runtime pins Espresso 3.7.0 because the Compose test artifact otherwise
selects an older transitive version that is incompatible with Android 16 input
injection.

The debug app calls
`http://10.0.2.2:8080/actuator/health/readiness`, which reaches the development
machine from the standard Android emulator. Override it for another development
host without editing source:

```powershell
.\gradlew.bat assembleDebug -PKINLY_BACKEND_READINESS_URL=http://192.0.2.10:8080/actuator/health/readiness
```

Debug builds permit cleartext traffic only to support local development.
Release builds disable cleartext traffic and use a deliberately invalid HTTPS
placeholder until a deployed environment is separately approved.

## View the app and UI showcase

The debug APK is written to
`app/build/outputs/apk/debug/app-debug.apk`. Install it on an attached Android
device or emulator from `android/`:

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat assembleDebug
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r `
  ".\app\build\outputs\apk\debug\app-debug.apk"
```

The debug build installs two launcher entries:

- **Kinly** opens the walking-skeleton app and its real backend readiness state.
- **Kinly UI Showcase** opens synthetic Ocean Sky components, state cards, and
  navigation without performing product actions. Select **Open Home preview**
  to view no-circle, circle, and unavailable Home states. In the circle state,
  the cards demonstrate paused, precise/fresh, approximate, and stale/offline
  sharing language.
- Select **Open sharing controls preview** to compare paused, approximate,
  precise, timed, and unavailable consent states. The controls change only
  synthetic preview state and never save a setting.
- Select **Open circle and membership preview** to compare no-circle, private
  circle, pending/expired invitation, and unavailable states. It performs no
  circle, invitation, role, or membership action.
- Select **Open Places preview** to compare loading, no-places, overview,
  uncertain/delayed, offline, and unavailable states. It uses no map, address,
  coordinate, location permission, network service, or alert delivery.
- Select **Open Care and Safety preview** to compare no-activity, overview,
  check-in, journey, offline, and unavailable states. It performs no send,
  response, journey, call, notification, or emergency action.
- Select **Open History and privacy preview** to compare loading, no-history,
  overview, access, offline, and unavailable states. It uses no map, movement
  data, retention policy, export, deletion, or access-changing action.

The showcase can also be opened directly:

```powershell
& "$env:ANDROID_HOME\platform-tools\adb.exe" shell am start `
  -n com.kinly.app/.ui.UiShowcaseActivity
```

For a physical phone, enable developer options and USB debugging before using
ADB, or transfer the APK and approve installation from that file source. The
default readiness URL is emulator-specific, so the main Kinly entry may
truthfully show `Unavailable` on a phone. The UI Showcase does not need a
backend or network connection.

The showcase activity and all synthetic screen previews exist only in debug
sources. Release manifests do not contain a showcase launcher or activity.

## Feature boundary

The local Android slice includes a provider-configured sign-in adapter using the
system browser, authorization code with PKCE, an exact app redirect, and a
minimal `/api/v1/me` profile confirmation. Provider settings are empty by
default, so an ordinary local build truthfully shows sign-in as unavailable.
When configured, access tokens are held through an Android Keystore-backed
encrypted session store and are cleared on logout, expiry, or server-reported
session revocation. A revoked session is labelled truthfully and offers a new
sign-in without displaying cached authenticated state. The backend owns the
device inventory and revocation rules; this local client does not register a
real push token or send notifications. Sign-in does not join a circle, request
location permission, collect location, or implement safety behaviour.

Feature 2A adds authenticated local private circles. Home provides an `All
circles` default and optional in-memory circle context; Settings creates,
renames, selects, leaves, and deletes through the versioned backend contract.
Owner-only and destructive actions are labelled and confirmed, and the UI
states cover loading, empty, offline, unavailable, stale membership, and ended
session. Circle membership does not enable location sharing. Circle lists and
selection are not persisted to disk, and logout clears the in-memory state.

Feature 2B adds adult member and pending-invitation management inside Settings.
An owner or administrator can create a recipient-bound local invitation, and
the one-time secret is offered through a masked sensitive clipboard action
without a delivery claim. A recipient reviews the inviter, circle, role, and
no-sharing boundary before accepting or declining. Permitted role changes,
removal, cancellation, and ownership transfer use server-owned authorization
and explicit destructive confirmation. Relationship state remains in memory;
offline cold start does not display stale members or invitations.

Feature 2C adds a separate subject-owned sharing card for the selected active
circle. It shows paused/active state, approximate or precise choice, ongoing or
one/eight/24-hour duration, the confirmed named audience, newly eligible adults
who remain excluded, native expansion confirmation, and immediate pause. Grant
and audience state stays in memory and is cleared on logout or lost context.
The card truthfully states that this build collects no location and requests no
location permission; role management cannot change another adult's choice.

Feature 3D adds the foreground-only location permission/state boundary. The
manifest declares coarse/fine permissions, but `ForegroundLocationViewModel`
requests no permission by itself: the host must explain the value first and
pass the platform result. Denied permission, membership loss, offline, and
unavailable states fail closed; samples stay in memory and no background work
starts. HTTP wiring and map presentation remain subsequent 3D packages.
`HttpForegroundLocationRepository` now maps the foreground sample contract to
the backend endpoint; it treats unauthorized, membership loss, offline, and
malformed responses as non-success states without persisting coordinates.
The Home screen now exposes a truthful foreground-location card; it does not
claim live data, map availability, or background collection.

The provider settings are supplied only as Gradle properties for an approved
environment:

- `KINLY_AUTH_ISSUER`
- `KINLY_AUTH_AUTHORIZE_URL`
- `KINLY_AUTH_TOKEN_URL`
- `KINLY_AUTH_CLIENT_ID`

No provider credentials, real account, or token belongs in source control,
fixtures, screenshots, or logs.
The non-Home tabs explicitly state that they are unavailable.
