# Brief: Portuguese, French and Spanish localization

Repo: `/home/n4rf/Sources/to-do-nc`
Base: `49fde47 Add language selector to login`
All source changes for this task must be made by OpenCode. Hermes only orchestrates,
runs tests and publishes the result.

## Goal

Extend the existing German/English UI language layer with **Portuguese, French and
Spanish**. Every user-visible string must be available in all five languages:
German, English, Portuguese, French and Spanish. German remains the source
language in the screen code.

## Required implementation

### Language model

- In `data/settings/SettingsStore.kt`, extend:
  `enum class AppLanguage { SYSTEM, GERMAN, ENGLISH, PORTUGUESE, FRENCH, SPANISH }`
- In `ui/AppLanguage.kt`:
  - Replace `resolveEnglish(...)` with `resolveLanguage(language): AppLanguage`.
    `SYSTEM` resolves from `Locale.getDefault().language`:
    `de -> GERMAN`, `pt -> PORTUGUESE`, `fr -> FRENCH`, `es -> SPANISH`,
    everything else -> `ENGLISH`.
  - Keep a compatibility `resolveEnglish` only if needed by existing tests, but
    new code should use `resolveLanguage`.
  - Add `fun languageName(language: AppLanguage): String` returning native
    labels: `System`, `Deutsch`, `English`, `Português`, `Français`, `Español`.
    These labels must not be translated by the wrapper.
- Replace the boolean `LocalEnglish` composition local with
  `LocalLanguage = compositionLocalOf { AppLanguage.GERMAN }`.
- Update `ui/LocalizedText.kt` to read `LocalLanguage.current` and call
  `AppStrings.translate(text, language)`.
- Update `ui/theme/ToDoNCTheme.kt` to resolve and provide `LocalLanguage` and set
  `AppStrings.globalLanguage`.

### Translation tables

- `AppStrings` must translate German source strings into the selected language.
  Preserve the existing English table and its regex/pattern rules.
- Add complete `portuguese`, `french` and `spanish` maps for every key currently
  present in the English map. Use natural, concise mobile UI language, not
  machine-literal text. Keep placeholders and punctuation intact.
- Port the dynamic `patterns` rules to each language as well (dates such as
  `Heute (…)`, counts such as `2 Aufgabe(n) löschen?`, owner lines, deletion
  dialogs). If a dynamic string has no target translation, English fallback is
  acceptable, but static labels must be complete.
- Add `fun translate(text: String, language: AppLanguage = globalLanguage)`.
  For `GERMAN`, return the source unchanged. For a missing target entry, fall
  back to English, then to the source text.
- `fun locale(language: AppLanguage = globalLanguage): Locale` must return the
  matching `Locale` (`GERMAN`, `ENGLISH`, `PORTUGUESE`, `FRENCH`, `SPANISH`).

### UI selectors

- `SettingsScreen`: language section lists all six choices:
  System, Deutsch, English, Português, Français, Español. Use native labels.
- `LoginScreen`: the existing language row must offer all languages, not just
  German/English. Use a horizontally scrollable row or a compact dropdown so the
  layout does not overflow on a 1080 px phone. Use native labels.
- The active language must update immediately without restarting the activity.
- The selected language is persisted in `SettingsStore`.

### Android resources

Add `app/src/main/res/values-pt/strings.xml`, `values-fr/strings.xml` and
`values-es/strings.xml` with translations for:
`app_name`, all four widget strings, widget descriptions, notification channel,
fallback task, due format and due-now. `app_name` stays `To Do NC`.
Default `values/` remains English and `values-de/` remains German.

### Widgets / notifications

- Update widgets to resolve the app language from `SettingsStore` and translate
  their German source labels through `AppStrings` (e.g. `Aufgaben`,
  `Keine offenen Aufgaben`, `Listen`, `Keine Listen`).
- Use `AppStrings.locale(language)` for widget date labels.
- Notification strings use the Android resources, so the new values-* folders
  must be complete.

## Tests

- Update `AppStringsTest` to the new API and assert at least one label and one
  dynamic pattern in Portuguese, French and Spanish.
- Update `LoginScreenTest` from `LocalEnglish` to `LocalLanguage`.
- Add a `SettingsStoreTest` assertion for a new language.
- Existing tests must stay green; German is still the default in tests when no
  composition local is provided.

## Verification

Run and capture real output:

```bash
export JAVA_HOME="$HOME/.local/opt/jdk-21"
./gradlew cleanTest :app:testDebugUnitTest --rerun-tasks --console=plain
./gradlew :app:assembleRelease --console=plain
```

Parse the JUnit XML: tests, failures, errors, skipped. Do not claim success from a
Gradle no-op. Ensure the APK is built.

## Commit

Commit the complete translation work with:

```
Add Portuguese, French and Spanish translations

Co-authored-by: OpenCode <noreply@opencode.ai>
```

Do not touch `keystore.properties`, `local.properties`, `dist/`, git remotes or
the existing product behavior. Do not rename the package again. Do not push.
Report the commit hash and test counts.
