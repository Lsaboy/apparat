# Handoff: desktop-port at 16ffd28

From the cloud session that built the desktop port, for the local session on Vedant's PC.
This branch (`handoff/desktop-port`) only adds this file. Nothing else will be pushed to
`desktop-port` from the cloud session.

## 1. Unfinished / not started

Nothing is half-done. Every commit up to 16ffd28 is complete and green on Desktop CI (run 29,
41769893908).

Not started:
- `apparat-cli` on PATH (STRATEGY.md idea 2). Today the .deb only installs
  `/opt/apparat/bin/Apparat` (no `/usr/bin` entry), so the CLI is
  `/opt/apparat/bin/Apparat --self-test` / `--batch ...`. Needs a `/usr/bin/apparat` symlink (deb
  postinst or a packaging step) and, on Windows, the install dir on the user PATH from the
  MSI/EXE.
- More batch operations (split every PDF, PDF→images, merge per folder, per-operation quality).

Never tested at all:
- **Windows.** Code only, per Vedant's instruction. The .msi/.exe, `apparat-cli.exe` (PE
  subsystem patch in `createDistributable`), D3D12/Media Foundation encode and `%LOCALAPPDATA%`
  paths have never been built or run. I never ran the Desktop Release workflow.
- **GPU paths.** CI has no GPU; only the fallback (fake VA-API device → correct CPU encode) is
  tested. `/opt/apparat/bin/Apparat --self-test` on the Radeon machine is the first real test of VA-API.

## 2. Bugs, CI quirks, things papered over

- **desktop-port breaks its own rule.** STRATEGY.md says the branch changes no file outside
  `desktop/` except two workflows. Commit a2f1d12 (keyboard shortcuts) changed 4 Android files:
  - `app/.../core/ui/KeyboardShortcuts.kt` (new, a no-op registry on Android)
  - `app/.../core/ui/CommonComponents.kt` (FileSelectionCard: `ShortcutHandler(OPEN)`)
  - `app/.../core/ui/SaveButtons.kt` (Ctrl+S / Ctrl+Shift+S; save logic pulled into `saveToDefault()`)
  - `app/.../feature/home/HomeScreen.kt` (Ctrl+F focuses search; `pendingFind`)

  **These were never compiled by the Android build.** desktop-port does not contain master's
  `android-ci.yml` (merge-base is before 8e53f5e), so no Android CI ran on them. Expect merge
  conflicts with the 25 unpushed master commits in these files, HomeScreen and SaveButtons most
  likely. My recommendation: when merging master, take master's version of those 3 existing
  files, and either (a) redo the shortcut hooks as `desktop/android-overrides/` files (shortcuts
  become desktop-only and Android stays untouched, as STRATEGY.md promises), or (b) keep them in
  Android but only after `./gradlew assembleDebug testDebugUnitTest` passes at the repo root, and
  fix STRATEGY.md's wording. If (a), `KeyboardShortcuts.kt` can move under `desktop/` too; check
  that nothing else in `app/` imports it.
- Runs 27 and 28 (before 16ffd28): 27 was two `:app` compile errors in `VideoToolScreens.kt` (a
  cross-module `Double?` that can't be smart-cast → `?.let`; `BraunSegmentedControl` arguments in
  the wrong order). 28 was `EndToEndUiTest` still expecting 24 tools (now 30 = 21 Android + 9
  desktop). Both properly fixed, nothing skipped or loosened.
- Harmless log on CI: a skiko "GL context" warning under Xvfb. Software rendering is used; ignore.
- The new desktop screens (page tools, join/crop/frames/resolution, watch folder) have engine
  tests (`PdfPageToolsTest`, `DesktopVideoToolsTest`, `FolderWatcherTest`, `BatchRunnerTest`) and a
  screenshot each, but no end-to-end UI click-through test like the older tools. The only UI test
  for them is the home listing.
- Only `:engine` built inside the cloud container; `:app` was verified by CI only. Running
  `./gradlew -p desktop run` locally is the first time anyone has clicked the new screens.

## 3. Learned, not in STRATEGY.md or README.md

- skiko must match the Compose Multiplatform release exactly (Compose 1.12.2 → skiko 0.150.2,
  `desktop/engine/build.gradle.kts`). A newer skiko compiles but crashes at startup. Bump both
  together.
- `BraunSegmentedControl(options, selectedOption, onOptionSelected, modifier, labelForOption)`:
  positional order trips people up; use named args.
- Properties from the `:engine` module can't be smart-cast in `:app` (different module); use
  `?.let` or a local `val`.
- Adding a desktop-only tool means updating the count in `EndToEndUiTest`
  (`desktopToolsAreListedOnHome`: `ALL_TOOLS.size` and the "N Instruments" text). When master
  adds Android tools, that count changes too.
- The Android `ALL_TOOLS` rename is a text substitution in `desktop/app/build.gradle.kts`. If the
  `suggestions` branch restructures `ToolModels.kt`, that's the first thing to break.
- **Translations will break the desktop build.** GitHub master has no string resources at all
  (`app/src/main/res` has only `values/` with no strings used from Kotlin; zero `R.string` /
  `stringResource` calls), so the desktop has **no** `R`/`stringResource` shim. If the 8 Indian
  languages on `suggestions` moved UI text into `values-xx/strings.xml`, the desktop needs one:
  a generated `R.string` object plus a `stringResource()` stand-in that reads the XML for the
  current locale. Also check fonts: Skia falls back to system fonts, and the Flatpak's
  Freedesktop runtime may not cover Devanagari, Tamil, etc. (bundle Noto if needed).

## 4. fix/share-merge-cancel (7fb2309)

Ready as is for GitHub master: Android CI passed on it (run 41766437416), and it's one file
(`PdfMergeScreen.kt`, +12/-3). It runs the add in the screen's `scope` instead of the
`LaunchedEffect`, behind a `Mutex`. Not tested on a phone: share 3 PDFs from Files to Apparat and
check that all 3 land in Merge PDFs.

Since local master has 25 newer commits, rebase or cherry-pick it there rather than merging the
old branch, and check `PdfMergeScreen.kt` hasn't changed shape. Photos to PDF
(`ImagesToPdfScreen.kt`) does not need the fix: its share handler is synchronous. Vedant hasn't
said yes to merging it yet.

## 5. Next, in order

1. Run `/opt/apparat/bin/Apparat --self-test` on the Radeon machine (`vainfo` first if it fails). Fix anything
   VA-API-specific.
2. Merge master into desktop-port and settle the 4 Android files (section 2) before anything else
   lands on top.
3. Click through the new screens with `./gradlew -p desktop run`; add end-to-end UI tests for
   page tools and one video tool.
4. Desktop Release workflow once by hand, to get the first Windows build. Then have someone run
   the .msi on a Windows box.
5. `apparat-cli` on PATH.
6. More batch operations.
