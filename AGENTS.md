# life-hub-android

Native Android app for [life-hub](https://github.com/SG303/life-hub): a
Kotlin WebView shell around the user's own life-hub server plus a configurable
"Heute" home screen widget (Jetpack Glance). Single user, talks to the
unchanged life-hub `/api/v1/*` API over HTTPS on a private network (LAN or
Tailscale). Distributed as a signed APK from GitHub Releases (Obtainium).
Public repository on GitHub (`SG303/life-hub-android`).

Follows the SG303 baseline v2 (`sgstack/global/AGENTS.md`,
`sgstack/baseline/tools.md`). If you cannot read those: work on a branch,
open a PR, merge only with green checks (squash); never commit secrets or
personal data; English for everything in the repo; talk to me in German.

## Commands

There is no Gradle project yet; it arrives with milestone 1. The planned
commands (JDK 21, Android SDK via `ANDROID_HOME`) are:

- Build debug APK: `./gradlew assembleDebug`
- Lint: `./gradlew lint`
- Unit tests: `./gradlew test`

Update this section when the Gradle project lands.

## Release

No releases yet. Planned: Semantic Versioning (`vX.Y.Z`) with `CHANGELOG.md`
(Keep a Changelog). A release script bumps the version and moves
`[Unreleased]` into a dated section on the pull request; after the merge to
`main`, CI creates the tag `v<version>`, builds the signed release APK and
attaches one predictably named APK to the GitHub release (for Obtainium).
`versionCode` is derived from the version
(`major * 1_000_000 + minor * 1_000 + patch`). Never create tags or releases
by hand.

## Conventions

- **life-hub is the source of truth:** the app stores no authoritative user
  data, only configuration and a small display cache. API contracts, routes
  and security rules (CSRF `Origin` check) come from `SG303/life-hub`; no
  server changes are required for this app.
- **HTTPS only, private network trust model:** no in-app login (matches
  life-hub v1). The server URL is entered on the device and is never
  hardcoded, committed or logged.
- **UI language vs. repo language:** user-facing strings are German with Swiss
  spelling (`ss`, never `ß`); code, comments, commits and docs are English.
- **Signing:** the release keystore and its passwords live only in GitHub
  Actions secrets (plus the owner's offline backup), never in Git.

## Deviations from baseline

Android/Kotlin is not yet part of `sgstack/baseline/tools.md` v2. The owner
decided to gain experience in this repo first and update the tool canon in
`sgstack` afterwards.

- `tool-canon` (package manager / build): Kotlin with Gradle (Kotlin DSL,
  Gradle wrapper, version catalog `gradle/libs.versions.toml`).
- `tool-canon` (lint / format): Android Lint; ktlint optional.
- `tool-canon` (tests): JUnit.
