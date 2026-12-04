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

JDK 21 and the Android SDK (`ANDROID_HOME`, or `sdk.dir` in the git-ignored
`local.properties`) with `platforms;android-37.1`. The app compiles against
API 37.1 (required by current AndroidX and Compose) and targets API 36.

- Build debug APK: `./gradlew assembleDebug` (application ID
  `io.github.sg303.lifehub.debug`, installs next to the release app)
- Lint: `./gradlew lint`
- Unit tests: `./gradlew test` (JSON fixtures in `app/src/test/resources/fixtures`)
- Prepare a release: `scripts/release.sh <major|minor|patch>` (see Release)

End-to-end on the emulator against the life-hub test harness:

1. In a life-hub checkout: `npm run build && npm run harness` (HTTPS proxy on
   `127.0.0.1:4643` with a throwaway self-signed certificate).
2. `adb reverse tcp:4643 tcp:4643`, then install the proxy certificate on the
   emulator as a user CA certificate (Settings → Security → Encryption &
   credentials → Install a certificate → CA certificate). Only debug builds
   trust user certificates.
3. Install the debug APK and enter `https://localhost:4643` as the server.

## Release

Semantic Versioning (`vX.Y.Z`) with `CHANGELOG.md` (Keep a Changelog).
`lifehub.version` in `gradle.properties` is the only place the version lives;
`versionCode` is derived from it (`major * 1_000_000 + minor * 1_000 + patch`).
`0.0.0` means "never released".

1. A pull request with user-visible changes (entries under `## [Unreleased]`)
   also releases them: run `scripts/release.sh <major|minor|patch>` in that
   branch and commit `gradle.properties` and `CHANGELOG.md` with the change.
2. After the merge, the `release` job in `.github/workflows/ci.yml` builds the
   signed APK, creates the tag `v<version>` and a GitHub release with the
   changelog section as notes (`scripts/release.sh notes`) and one asset,
   `life-hub-android-v<version>.apk` (for Obtainium). If the release already
   exists, it does nothing.
3. Never create, move or reuse tags or releases by hand.

Signing needs the repository secrets `LIFEHUB_KEYSTORE_BASE64`,
`LIFEHUB_KEYSTORE_PASSWORD`, `LIFEHUB_KEY_ALIAS` and `LIFEHUB_KEY_PASSWORD`.
`ReleaseTest` fails when `gradle.properties` and `CHANGELOG.md` disagree.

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
- **Layout** (`app/src/main/java/io/github/sg303/lifehub/`): `web/` (WebView
  shell, link policy, deep links), `settings/`, `widget/` (Glance widget,
  snapshot projection, configuration), `notify/` (notification channels and
  rules for agent chats and due tasks), `sync/` (refresh and check-off via
  WorkManager), `api/` (HTTPS client and DTOs), `core/` (server origin,
  DataStore).
- **Widget data flow:** no network calls in Glance code. Workers fetch,
  `Projection.merge` builds a small snapshot (kept per section on failure), the
  widget renders it from DataStore. The display cache lives in its own
  DataStore file, excluded from backup (`data_extraction_rules.xml`).
- **Notifications:** one channel per kind, switched in Android's notification
  settings; the app has no switches of its own. They come from the same
  refresh (polling, no push service). `Sync.reschedule` keeps background work
  running only while a widget exists or a channel is enabled.
- **Link boundary:** only the configured origin loads in the WebView;
  `LinkPolicy` decides everything else (external `http`/`https`, sanitized
  `intent://`, everything else blocked). Never add `addJavascriptInterface`.

## Deviations from baseline

Android/Kotlin is not yet part of `sgstack/baseline/tools.md` v2. The owner
decided to gain experience in this repo first and update the tool canon in
`sgstack` afterwards.

- `tool-canon` (package manager / build): Kotlin with Gradle (Kotlin DSL,
  Gradle wrapper, version catalog `gradle/libs.versions.toml`).
- `tool-canon` (lint / format): Android Lint; ktlint optional.
- `tool-canon` (tests): JUnit.
