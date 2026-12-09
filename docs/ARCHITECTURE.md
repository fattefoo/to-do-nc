# Architecture

## Layers

- **Domain** (`domain/`) contains immutable task/list models, validation rules,
  conflict merging, recurrence calculation and sync-facing value types. It has no
  Android dependencies where possible.
- **Data** (`data/`) contains the Room database, CalDAV/WebDAV client, iCalendar
  codec, synchronization engine, reminders, attachments and secure credential
  storage.
- **UI** (`ui/`) contains Compose screens and view models and is wired through a
  small manual dependency container (`AppContainer`).
- **Widgets** (`widget/`) use Jetpack Glance and read the same local database.

## Synchronization

`SyncEngine` performs a CalDAV `sync-collection` per writable calendar, parses
VTODOs, merges them with the local Room state and applies pending local changes.
Optimistic local edits are written together with a pending operation. Conflicts
are resolved field-by-field with a server-wins policy for concurrent edits.

SQLite is the source of truth for the UI. Network access is never required to
render a list.

## Accounts and storage

Each account has a stable ID derived from the normalized server URL and login
name. The active account selects the Room database name:

- the original account keeps the existing database file;
- additional accounts use an account-specific database file.

Switching or adding an account rebuilds the dependency container and restarts the
activity so every repository points at the correct database. Credentials live in
an encrypted vault in Android Keystore.

## Recurrence

Recurring tasks use the RRULE of the VTODO. On completion, `RecurrenceEngine`
computes the next occurrence and reopens the same task UID with an updated due
date and reminder instead of creating a duplicate. `COUNT`/`UNTIL` semantics are
preserved through a series anchor property.

## Attachments

An attachment is selected through the Android document picker. The file is
uploaded to the signed-in user's Nextcloud Files and referenced as a CalDAV
`ATTACH` property. Only the reference is removed when an attachment is detached;
the file in Nextcloud is retained.

## Localization

The UI source language is German. `AppStrings` provides the English translation
table and `LocalizedText` applies it at the Compose rendering boundary. Language
selection is persisted in `SettingsStore`. Android resources provide localized
widget and notification labels.
