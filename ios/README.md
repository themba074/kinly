# Kinly iOS

The native SwiftUI foundation uses the approved Ocean Sky four-tab shell:
Home, Safety, History, and Settings. A labelled Home control opens the
unavailable Places screen. Home shows truthful backend and sign-in status.

Feature 3E adds a UserDefaults-backed foreground sample queue. Offline samples
remain pending until a later foreground retry, successful uploads remove their
sample IDs, and logout or revoked access clears the queue. It does not enable
background collection.
The local identity work package uses the system browser with authorization code
and PKCE, exact redirect/state validation, Keychain-backed session storage, and
`/api/v1/me` profile confirmation when provider settings are supplied. Empty
settings keep sign-in visibly unavailable. Sign-in does not join a circle,
request location permission, collect location, register push, or implement
safety behaviour.

When `/api/v1/me` reports a revoked local device session, the Keychain entry is
cleared and Home shows an accessible “Session revoked” state with an honest
sign-in-again action. Device inventory and revocation authorization remain
server-owned; no real push token or notification provider is configured.

Feature 2A adds the authenticated local private-circle lifecycle while keeping
the four-tab shell. Home defaults to `All circles` and can select an in-memory
circle context. Settings creates, renames, selects, leaves, and deletes through
the versioned backend contract with native destructive confirmation. Loading,
empty, offline, unavailable, stale membership, and ended-session states are
truthful and accessible. Circle membership does not enable location sharing;
no circle list or selection is persisted to disk.

Feature 2B adds adult invitation and membership management in Settings. The
one-time local secret is never rendered and is copied only after a user action
to a local-only pasteboard item that expires after ten minutes. The recipient
reviews the inviter, circle, Member role, expiry, and explicit no-sharing
boundary before accepting or declining. Owner/administrator permissions,
member removal, role changes, cancellation, and ownership transfer remain
server-owned and use native confirmation. No notification or delivery provider,
location access, consent grant, or persistent relationship cache is added.

Feature 2C adds a separate subject-owned sharing card for the selected active
circle. It shows paused/active state, approximate or precise choice, ongoing or
one/eight/24-hour duration, confirmed and newly eligible audiences, native
expansion confirmation, and immediate pause. The state stays in memory and is
cleared with session or circle context. The UI requests no location permission,
collects no location, and does not let a circle role override another adult.

Feature 3D adds a Core Location-backed foreground state boundary through
`ForegroundLocationModel`. Reduced accuracy is accepted as a truthful platform
state, denial explains the value before any request, membership loss clears the
state, and no background mode or persistent sample is introduced. HTTP upload
wiring and map presentation remain subsequent 3D packages; simulator,
physical-device, and interactive VoiceOver verification are still required.
`HTTPForegroundLocationService` maps the foreground sample to the backend with
no-store semantics and maps unauthorized, membership-loss, offline, and
malformed responses to non-success states.
The Home screen now exposes the same truthful foreground-location card without
claiming live data, map availability, or background collection.

## Build and test

The project requires macOS with stable Xcode. From the repository root:

```bash
xcodebuild test \
  -project ios/Kinly.xcodeproj \
  -scheme Kinly \
  -destination 'platform=iOS Simulator,name=iPhone 17,OS=latest' \
  CODE_SIGNING_ALLOWED=NO
```

Open `ios/Kinly.xcodeproj` in Xcode to run the app interactively. This Windows
workspace cannot launch an iOS simulator, so the public standard macOS workflow
is the executable verification path.

To open the synthetic UI showcase in a Debug run, add the launch argument
`--kinly-ui-showcase`. The showcase covers the approved Home, sharing, circle,
Places, care/Safety, and history/privacy states without live data or product
actions. Its code and launch route are compiled out of Release builds.

Debug builds may call the local development readiness endpoint at
`http://localhost:8080/actuator/health/readiness`. Only the Debug plist permits
that localhost exception. Release uses the deliberately invalid HTTPS host
`kinly.invalid` until a deployed environment is separately approved.

Provider settings are Info.plist values for an approved environment:
`KinlyAuthIssuer`, `KinlyAuthAuthorizeURL`, `KinlyAuthTokenURL`,
`KinlyAuthClientID`, and `KinlyAuthMeURL`. No provider credentials, real
accounts, access tokens, or callback secrets belong in source control, fixtures,
screenshots, or logs.

The approved minimum deployment target is iOS 17. The support policy and device
matrix are recorded in
`../docs/decisions/0001-supported-platforms-and-device-matrix.md`.
