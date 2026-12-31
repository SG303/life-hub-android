# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.8.0] - 2026-12-31

### Added

- English: the app now speaks German and English. It follows the language of the phone (German for every German region, English for everything else); from Android 13 you can also choose it for this app alone in Android's settings under "App languages". The widget, notification channel names and app-icon shortcuts follow a change, and your settings stay as they are.

## [0.7.0] - 2026-12-29

### Added

- Sign in once on life-hub's own page (Mehr → Konto → Anmelden, life-hub 0.32 or newer), and the widget and notifications get their access by themselves: the app fetches a key of its own ("Android-App" under Mehr → API-Schlüssel) and stores it encrypted. There is nothing to copy, and the app never stores your password. As long as life-hub does not require a sign-in, everything also works without one.
- When life-hub requires a sign-in and the access has ended, the widget and one notification say "Bitte neu anmelden"; a tap opens the sign-in page. Android's notification settings have a new kind "Anmeldung" for it.

### Fixed

- Checking off a task and the refresh button in the widget work again in the released app; they did nothing there.

### Security

- The app's key and the WebView data, including the life-hub session, are left out of Android's cloud backup and device transfer.

## [0.6.1] - 2026-12-29

### Changed

- Updated the AndroidX Core library (`core-ktx`) from 1.19.1 to 1.20.0.

## [0.6.0] - 2026-12-25

### Changed

- New colors matching life-hub 0.28: graphite with olive only for small signals, in the app icon, shortcuts, native screens and the widget. The widget now uses life-hub's own light and dark colors instead of the system's Material You palette.
- The shortcut "Neuer Chat" and the "Vom Agent" mark in the widget show a speech bubble, "Neue Aufgabe" a plus sign.
- The area behind the navigation bar continues life-hub's bottom bar.

## [0.5.0] - 2026-12-04

### Added

- App icon quicksteps (launcher shortcuts) for "Neuer Chat", "Neue Aufgabe" and "Feeds" alongside "Einstellungen", matching the PWA shortcuts.

## [0.4.0] - 2026-12-04

### Added

- Notifications for new agent chats and, every morning at about 08:00, for overdue and due-today tasks; with a single due task, "Erledigt" checks it off right from the notification. Switch each kind on or off in Android's notification settings, reachable from "Benachrichtigungen" in the app settings. Agent chats arrive with the background refresh interval, so up to 15 to 60 minutes late.

### Fixed

- Opening a chat from a notification or the widget right after checking off a task no longer lands on "Heute" instead of the chat.

## [0.3.0] - 2026-12-03

### Added

- Opacity slider for the "Heute" widget: each widget sets how strongly its background covers the wallpaper, with a small preview. Text stays fully visible.

## [0.2.0] - 2026-12-03

### Changed

- Widget: chats appear as cards with up to two title lines, the time of the last activity, "Neu", "Angeheftet" and "Vom Agent", plus a link to all chats.

## [0.1.1] - 2026-12-03

### Fixed

- Pop-up windows such as "Neue Aufgabe" and "Neue Quelle" now open instead of only dimming the screen.
- Haptic feedback works in the app, e.g. when a long press on the chat button starts a new chat.

## [0.1.0] - 2026-12-01

### Added

- App shell that opens your life-hub server in a hardened WebView, with deep links, external links in the browser, file picker for OPML import and a screen for when the server is unreachable.
- Settings for the server address (HTTPS only, checked against `/api/v1/health`) and the widget refresh interval, also reachable from a launcher shortcut.
- "Heute" home screen widget with a status header (agent, unread chats, last update, refresh), tasks you can check off and open chats; each widget chooses its blocks.
- Background refresh while a widget exists, and right after leaving the app.

[Unreleased]: https://github.com/SG303/life-hub-android/compare/v0.8.0...HEAD
[0.8.0]: https://github.com/SG303/life-hub-android/compare/v0.7.0...v0.8.0
[0.7.0]: https://github.com/SG303/life-hub-android/compare/v0.6.1...v0.7.0
[0.6.1]: https://github.com/SG303/life-hub-android/compare/v0.6.0...v0.6.1
[0.6.0]: https://github.com/SG303/life-hub-android/compare/v0.5.0...v0.6.0
[0.5.0]: https://github.com/SG303/life-hub-android/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/SG303/life-hub-android/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/SG303/life-hub-android/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/SG303/life-hub-android/compare/v0.1.1...v0.2.0
[0.1.1]: https://github.com/SG303/life-hub-android/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/SG303/life-hub-android/releases/tag/v0.1.0
