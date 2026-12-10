# Brief: Opaque quick-add composer and collapse options when keyboard hides

Repo: `~/Sources/to-do-nc`
Baseline: commit `7dadf84` (v1.6.6), clean working tree.
Current tablet screenshot: `/home/n4rf/.hermes/cache/scratch/fullwidth-166.png`

Two user-visible defects in `QuickAddTaskComposer`
(`app/src/main/java/de/todonc/ui/screen/TaskListScreen.kt`):

1. The composer background is translucent. `Surface` currently uses
   `MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)`, so task rows show
   through it. The composer must use an **opaque** Material surface color
   (`surfaceContainerHigh` or `surface`), with no alpha/transparency. Keep the existing
   rounded shape and elevation.

2. When the software keyboard is hidden, the row with “Fälligkeitsdatum hinzufügen”,
   “Erinnerung” and “Wiederholen” must be hidden. The composer should collapse to only the
   single row containing the checkbox, title field, submit and close controls. When the
   keyboard becomes visible again, the timing row returns. Do not reserve empty space for
   the hidden row; the composer height must shrink accordingly.

Implementation requirements:
- Detect IME visibility in Compose, for example with
  `WindowInsets.isImeVisible` (Compose foundation) or
  `WindowInsets.ime.getBottom(LocalDensity.current) > 0`; use the available Compose API
  for this project. Do not fake this with focus state if it does not track keyboard hide/show.
- Always show the title row (checkbox, title, submit, close).
- Render the timing-options `Row` only while the IME is visible.
- Preserve the full-width tablet overlay, the FAB behavior, phone behavior, and the
  left alignment of the timing row from commit `1cc6f34`.
- The title field should still be focusable and submit/dismiss correctly when the keyboard
  is hidden.
- Add a test-friendly seam if needed (`showTimingOptions` parameter or a small extracted
  composable) and a regression test that:
  - composer is opaque (or at least uses a non-alpha surface color; expose/assert the
    chosen color if practical),
  - timing row is present in the expanded/keyboard state,
  - timing row is absent in the collapsed/keyboard-hidden state.
- Do not change trash, list recovery, sync, or unrelated UI.

Verify:
```bash
cd ~/Sources/to-do-nc
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:assembleRelease --console=plain
```
Report actual JUnit XML counts. One commit:
`Make quick-add opaque and collapse options without keyboard`
with trailer `Co-authored-by: OpenCode <noreply@opencode.ai>`.
Do not install the APK; Hermes handles device verification.
