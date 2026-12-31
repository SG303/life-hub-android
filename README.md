<p align="center"><img src="assets/icon.svg" alt="life-hub-android logo" width="160"></p>
<h1 align="center">life-hub-android</h1>
<p align="center"><b>Native Android companion for life-hub with a home screen widget</b></p>

> [!NOTE]
> Personal project, built with AI coding agents under my supervision. Review the code carefully before you use it.

## Table of Contents

- [What it does](#what-it-does)
- [Install](#install)
- [Building](#building)
- [Status](#status)
- [License](#license)

## What it does

Native Android companion for [life-hub](https://github.com/SG303/life-hub):
one app icon that opens your own life-hub server, plus a configurable "Heute"
(English: "Today") home screen widget for tasks, status, chats and feeds.

- Opens your life-hub server (`https://` only) in a hardened WebView instead
  of the browser PWA, with app-icon shortcuts for "Neuer Chat", "Neue Aufgabe",
  "Feeds" and "Einstellungen".
- Shows a home screen widget with today's tasks and other life-hub blocks,
  refreshed in the background.
- Notifies you about new agent chats and, each morning at about 08:00, about
  overdue and due-today tasks. Agent chats arrive with the background refresh
  (every 15 to 60 minutes), not instantly.
- Uses life-hub's own sign-in: after you sign in once inside the app, the widget
  and notifications get a key of their own, without anything to copy. The app
  never stores your password.
- Talks only to the existing life-hub `/api/v1/*` API; nothing changes on the
  server.

The app is in German and English. It follows the phone's language: German for
any German region, English otherwise. From Android 13 you can also set it for
this app only, under Android's settings → Apps → Life Hub → Language. The life-hub
pages inside the app keep their own language setting.

Android 12 or newer. The life-hub server must be reachable over HTTPS with a
valid certificate (for example behind a reverse proxy or Tailscale Serve).

## Install

Install with [Obtainium](https://github.com/ImranR98/Obtainium) from
`https://github.com/SG303/life-hub-android`: each GitHub release carries one
signed APK. On first start, enter your server address, e.g.
`https://hub.example.com`. Then add the "Heute" widget from your launcher's
widget list and choose which blocks it shows and how opaque its background is.
For notifications, tap "Benachrichtigungen" in the app settings and allow
them; each kind can be switched off in Android's notification settings.

### Signing in

life-hub 0.35 or newer requires a sign-in, once per device.

1. Open the app. life-hub shows its sign-in page by itself; sign in with your
   life-hub account. If there is none yet, life-hub first asks you to create it
   (see "Account" in the [life-hub README](https://github.com/SG303/life-hub#account)).
2. Go back to the home screen. Under **Mehr → API-Schlüssel**, life-hub now
   lists the key "Android-App" with the time it was last used.

The key is stored encrypted on the device, is not part of Android's backup, and
ends when you sign out or change the server address. If you lose the phone,
revoke "Android-App" in life-hub: that also signs the app out. When the
access has ended, the widget and a notification say "Bitte neu anmelden"; tap
either one to sign in again.

## Building

Requirements: JDK 21 and the Android SDK with `platforms;android-37.1`
(`ANDROID_HOME`).

```sh
./gradlew lint test assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/` and installs next to the
release app. See [AGENTS.md](AGENTS.md) for testing against life-hub's local
test harness and for the release process.

## Status

Personal project, built with AI coding agents under my supervision. There is
no support and no stability guarantee; review the code carefully before you
rely on it. See [LICENSE](LICENSE) for the warranty terms.

## License

[MIT](LICENSE)
