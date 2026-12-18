# Feature 3F proposal — Ocean Sky v2 map-first mobile UI

## User outcome

When a signed-in member opens Kinly, the app should feel like the approved
Ocean Sky v2 concept: Home is map-first, the four primary destinations are
consistent, and the visual hierarchy makes care, freshness, consent, and
uncertainty easy to understand.

## Scope

- Rework the Android and iOS Home shell to match the v2 hierarchy: quiet map
  surface, member markers, circle/member status sheet, and gentle check-in
  action.
- Make the four destinations explicit and consistent: Home, Safety, History,
  and Settings. Places remains a labelled Home action, as defined by the design
  system.
- Apply the exact Ocean Sky tokens from `docs/DESIGN_SYSTEM.md`, including
  `#0B2E59`, `#0756A3`, `#25A9E8`, `#DDF3FF`, `#F3FAFE`, and the documented
  status colors.
- Preserve truthful local/synthetic boundaries. A map provider, live member
  coordinates, background collection, SOS dispatch, and fabricated history are
  excluded until their roadmap features exist.
- Keep accessibility semantics, consent visibility, stale/approximate/offline
  states, and platform-native navigation behavior.

## Acceptance criteria

1. Android and iOS render the same four-tab hierarchy and selected-tab meaning.
2. Home presents a map-first layout without implying live map data when none is
   available; the unavailable/offline state is explicit.
3. Ocean Sky token values are centralized and match the design-system table.
4. Status is never communicated by color alone; stale, approximate, paused,
   and offline states include readable text and accessibility values.
5. The gentle check-in action is visually distinct from SOS and does not send a
   notification in this UI-only slice.
6. Native unit/UI tests cover selected navigation, large text/layout behavior,
   accessibility labels, and truthful unavailable/offline states.
7. No location permission, provider, cloud resource, or precise coordinate is
   added by this feature.

## Design and alternatives

The design follows the canonical v2 mockup and the existing native foundations.
It keeps SwiftUI and Jetpack Compose rather than introducing a cross-platform
UI layer. A pixel-for-pixel shared implementation was rejected because native
navigation, Dynamic Type, Material behavior, and accessibility need platform
appropriate controls.

## Risks and decisions to sanity-check

- The mockup contains map imagery and member photos; the first implementation
  must use clearly labelled synthetic/unavailable surfaces until those product
  capabilities are approved.
- Exact token values need contrast checks in real components before release.
- The current app has truthful foundation cards but not a map provider or live
  member feed; this feature must not hide that boundary behind visual polish.

## Verification and close-out evidence

The feature is not complete until Android and iOS tests pass, accessibility and
large-text behavior are recorded, the roadmap header is updated, and the APK
and simulator evidence identify synthetic/unavailable states accurately.
