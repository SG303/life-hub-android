# life-hub-android

Native Android companion for [life-hub](https://github.com/SG303/life-hub):
one app icon that opens your own life-hub server, plus a configurable "Heute"
home screen widget for tasks, status, chats and feeds.

> [!NOTE]
> Personal project, built with AI coding agents under my supervision. Review the code carefully before you use it.

## What it does

- Opens your life-hub server (`https://` only) in a hardened WebView instead
  of the browser PWA.
- Shows a home screen widget with today's tasks and other life-hub blocks,
  refreshed in the background.
- Talks only to the existing life-hub `/api/v1/*` API; nothing changes on the
  server.

Android 12 or newer. The life-hub server must be reachable over HTTPS with a
valid certificate (for example behind a reverse proxy or Tailscale Serve).

## Install

Install with [Obtainium](https://github.com/ImranR98/Obtainium) from
`https://github.com/SG303/life-hub-android`: each GitHub release carries one
signed APK. On first start, enter your server address, e.g.
`https://hub.example.com`. Then add the "Heute" widget from your launcher's
widget list and choose which blocks it shows and how opaque its background is.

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
