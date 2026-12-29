# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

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

[Unreleased]: https://github.com/SG303/life-hub-android/compare/v0.6.1...HEAD
[0.6.1]: https://github.com/SG303/life-hub-android/compare/v0.6.0...v0.6.1
[0.6.0]: https://github.com/SG303/life-hub-android/compare/v0.5.0...v0.6.0
[0.5.0]: https://github.com/SG303/life-hub-android/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/SG303/life-hub-android/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/SG303/life-hub-android/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/SG303/life-hub-android/compare/v0.1.1...v0.2.0
[0.1.1]: https://github.com/SG303/life-hub-android/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/SG303/life-hub-android/releases/tag/v0.1.0
