# To Do NC

A native Android task client for Nextcloud. To Do NC synchronizes task lists and
to-dos over CalDAV (`VTODO`) and keeps working when the network is unavailable.

## Features

- Nextcloud CalDAV sign-in with secure app-password storage (Android Keystore)
- Multiple accounts with separate local databases and account switching
- Lists, sublists, tasks and steps
- My Day, planned tasks, important tasks and search
- Due dates, reminders, manual sorting and recurring tasks
- File attachments stored in Nextcloud Files and referenced as `ATTACH` in VTODO
- List sharing and member information
- A configurable home-screen widget that opens a selected writable task list
- Two-pane tablet layout with a persistent last-used list (default: My Day)
- Light, dark and dynamic color themes
- English, German, Portuguese, French and Spanish UI

## Requirements

- Android 8.0 (API 26) or newer
- A Nextcloud instance with the Tasks/CalDAV backend enabled
- An app password for the account

## Build

The project requires JDK 21 and Android SDK 37. The SDK location is read from
`local.properties`.

```bash
export JAVA_HOME="$HOME/.local/opt/jdk-21"
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

The release APK is written to `app/build/outputs/apk/release/app-release.apk`.
Release signing is configured through `keystore.properties`; that file is
intentionally not part of version control.

## Project layout

```
app/src/main/java/de/todonc/
  data/          CalDAV, Room, sync, credentials, reminders, attachments
  domain/        Task/list models, validation, conflicts, recurrence
  ui/            Compose screens, navigation, theme, localization
  widget/        Glance home-screen widgets
app/src/test/    Unit and Robolectric tests
```

## Localization

The screen code uses German source strings, and a translation boundary applies
the selected language at render time. The language can be changed in **Settings →
Language**:

- **System** — follows the device language (German, Portuguese, French, Spanish,
  otherwise English)
- **Deutsch**
- **English**
- **Português**
- **Français**
- **Español**

Widget labels and notification strings are provided through Android resources
(`values/` for English, `values-de/`, `values-pt/`, `values-fr/` and
`values-es/` for the other languages).

## Data and privacy

- Credentials are encrypted with a key held by Android Keystore.
- Task data is cached in a local Room database.
- Attachments are uploaded to the signed-in user's Nextcloud Files and are
  referenced by URL from the task.
- The app contains no analytics or third-party tracking SDKs.

## License

Apache License 2.0. See `LICENSE` for the full text.
