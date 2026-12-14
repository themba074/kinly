# Kinly

Kinly is a consent-first family safety and location-sharing application. It is
intended to provide the reassurance people expect from products such as
Life360 while giving every circle member clear, equal control over what they
share, with whom, and for how long.

This repository is in the **incremental walking-skeleton phase**. The static
files under `dist/` are a visual concept only. They are not the production
application and do not determine the final architecture.

## Start here

1. Read [the product requirements](docs/PRD.md) for the problem, users, MVP,
   safety model, and success measures.
2. Read [the technical specification](docs/TECH_SPEC.md) for the Java-first
   architecture, mobile approach, data model, and delivery plan.
3. Read [the design system](docs/DESIGN_SYSTEM.md) for the approved Ocean Sky
   visual direction and shared UI tokens.
4. Use [the incremental feature roadmap](docs/FEATURE_ROADMAP.md) to select one
   small implementation slice at a time.
5. Read [the agent guide](AGENTS.md) before asking an AI agent to change the
   project.

## Approved stack

- Android: Kotlin, Jetpack Compose, Android location APIs
- iOS: Swift, SwiftUI, Core Location
- Backend: Java, Spring Boot, Gradle
- Data: PostgreSQL with PostGIS; Redis for short-lived state and queues
- Events: begin with a transactional outbox; introduce Kafka only when load or
  independent consumers justify it
- Infrastructure: AWS, Docker, Terraform, GitHub Actions
- Web operations console: TypeScript and React, introduced only when needed

Native mobile applications are deliberate. Reliable background location,
battery-aware tracking, permissions, and emergency behavior are core product
capabilities, so they should not depend on a cross-platform abstraction that
hides platform-specific behavior.

## Current artifacts

- `dist/`: disposable interactive visual concept for Kinly
- `docs/PRD.md`: product source of truth
- `docs/TECH_SPEC.md`: technical source of truth
- `docs/DESIGN_SYSTEM.md`: approved Ocean Sky visual direction
- `docs/FEATURE_ROADMAP.md`: the single gated delivery plan, current boundary,
  and completed-foundation record
- `docs/mockups/kinly-map-first-ocean-sky-v2.png`: canonical map-first Ocean
  Sky UI concept with four primary tabs and Places opened from Home
- `docs/mockups/kinly-selected-ui.png`: superseded five-tab Ocean Sky concept,
  retained for design history
- `docs/decisions/`: architecture decision records as decisions are approved
- `AGENTS.md`: working agreement for human and AI contributors

## Important product boundary

Kinly can help trusted people share location and coordinate during stressful
situations. It must never claim to guarantee safety, prevent crime, detect every
crash, or dispatch emergency services unless a verified integration actually
does so. Emergency copy and flows must always state their real limitations.

## Local guardrails

Run the repository safety/formatting check from the repository root:

```powershell
.\scripts\verify-repository.ps1
```

With Docker running, scan the resolved backend and shipped Android release
dependencies using the immutable OSV Scanner image:

```powershell
.\scripts\scan-dependencies.ps1
```

The GitHub workflows run only for a public repository, where standard hosted
runners are available at no charge. A private repository skips those jobs; the
local commands remain authoritative.

## Status

The backend/local-services foundation, Android Ocean Sky shell, and debug UI
exploration through UI4 and delivery foundations through 0G are complete.
Feature 1A identity decisions are complete. The iOS 17 Xcode project,
four-tab Ocean Sky shell, backend status, and debug showcase pass accessibility,
UI, Release, and actual iOS 17.5 simulator checks with retained screenshot
evidence. Interactive VoiceOver and physical-device review remain unverified.
ADR 0003 and the identity threat model are approved. Features 1A through 1C are
complete for the local MVP identity/device boundary. The exact current
feature, work package, and next action are maintained only in the header of
`docs/FEATURE_ROADMAP.md`. Features 2A and 2B are complete across the contract,
backend, Android, and iOS. Feature 2B's local adult invitation and membership
lifecycle passed backend, Android, current-runtime iOS, iOS 17.5, and repository
CI. Android connected UI, physical-device review, and interactive VoiceOver
remain unverified. Feature 2C is complete across the contract, backend,
Android, iOS, verification, and documentation packages. Its saved adult sharing
choice collects no location and requests no location permission. Feature 2D
remains planned and unapproved.
Managed-provider verification remains gated by the
ZAR 0 boundary. Real hosted identity, consent, location, notification,
safety, and AWS behaviour remain unimplemented.
The spending ceiling is ZAR 0; cloud resources, paid services, and trials that
can become billable are outside the approved boundary. See
`docs/FEATURE_ROADMAP.md` for the single current status and delivery order.
