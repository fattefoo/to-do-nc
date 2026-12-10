# Brief: Quick-add action row left alignment

Repo: `~/Sources/to-do-nc`
Baseline: commit `0306b3f` (v1.6.4), clean working tree.
User-visible defect, current tablet screenshot: `/home/n4rf/.hermes/cache/scratch/current-tablet.png`

In the quick-add composer, the timing options row (“Fälligkeitsdatum hinzufügen”,
“Erinnerung”, “Wiederholen”) is too far right: it starts at x≈52.dp inside the
composer, below the title. The user wants it **left-aligned with the checkbox**.

Exact requested layout:
- Keep the composer two-row structure: title row on top, timing-options row below it.
- The timing-options row must start at the **left edge of the checkbox**, not under the
  title text and not 52.dp inset.
- In `QuickAddTaskComposer` in
  `app/src/main/java/de/todonc/ui/screen/TaskListScreen.kt`, the timing row currently has
  `padding(start = 52.dp, top = 2.dp, bottom = 2.dp)`.
  The checkbox is inside the parent Column with `padding(horizontal = 14.dp)`; the
  parent Column already has 4.dp padding. Set the timing row's start padding to `14.dp`
  (so its left edge matches the checkbox), keep it below the title, and keep the existing
  horizontal scroll for narrow screens.
- Do not change the title row, send/close buttons, checkbox, chips, phone layout or any
  other screen.
- Add a Compose regression test that asserts the timing row's left bound equals the
  checkbox's left bound in the quick-add composer (use `getBoundsInRoot()` or a test tag
  on the checkbox/timing row). If exact bounds are brittle, expose a shared inset constant
  and assert both use it; do not weaken the assertion to “exists”.
- Verify with:
  `JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain`
  and `assembleRelease`; inspect JUnit XML counts.
- One commit, message `Align quick-add timing row with checkbox`, trailer
  `Co-authored-by: OpenCode <noreply@opencode.ai>`. Do not install the APK.
