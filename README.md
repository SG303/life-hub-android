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

The app is in an early planning stage; there is no code yet.

## Building

Build instructions follow with the first Gradle project. Requirements: JDK 21
and the Android SDK (`ANDROID_HOME`).

## Status

Personal project, built with AI coding agents under my supervision. There is
no support and no stability guarantee; review the code carefully before you
rely on it. See [LICENSE](LICENSE) for the warranty terms.

## License

[MIT](LICENSE)
