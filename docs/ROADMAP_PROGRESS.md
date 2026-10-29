# Roadmap progress

Working list for building every item in `PROJECT_GUIDE.md` §7, smallest first (owner request,
30 Oct 2026). One item per commit on `master`. An agent picking this up mid-way: read this file,
then the matching §7 section of the guide, then carry on with the first item not marked done.

## How each item is done

1. Touch the heartbeat first and every ~15 minutes while working:
   `touch .git/roadmap-heartbeat` (an optional automatic resume task would skip its run while this is fresh).
2. Build the item. Follow the guide's §4 rules.
3. `./gradlew :app:testDebugUnitTest :app:assembleDebug` must pass. Add unit tests for new engine
   logic.
4. Emulator check: start `Pixel_7_API_34` if `adb devices` shows nothing
   (`~/Android/Sdk/emulator/emulator -avd Pixel_7_API_34 -no-snapshot-save -no-audio &`), install
   `app/build/outputs/apk/debug/Apparat-debug.apk`, drive the new flow with `adb shell input`, take
   screenshots (`adb exec-out screencap -p`) and look at them. Test files: `test-media/` (push to
   `/sdcard/Download/`).
5. For items that add a library: `./gradlew assemblePreview` too (R8 keep rules).
6. Commit with a conventional message ending in
   `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`, then mark the item done here (same
   commit).

## Items (in order)

| # | Item | Guide | Size | Status |
|---|------|-------|------|--------|
| 1 | Doc fixes: guide version header, known limitations, patch-notes "password-protect" line | — | XS | done |
| 2 | Video shrink to a target size (MB) | 7.9 | S | todo |
| 3 | Protect PDF (add password) | 7.10 | S | todo |
| 4 | Local crash log + Settings → Share crash log | 7.10 | S | todo |
| 5 | CI on every push (unit tests + assembleDebug) | 7.10 | S | todo |
| 6 | Recent results list | 7.10 | S | todo |
| 7 | Baseline Profile | 7.10 | S | todo |
| 8 | Page numbers / watermark for PDFs | 7.10 | S–M | todo |
| 9 | Batch photo shrink | 7.6 | M | todo |
| 10 | Compress PDF to a target size | 7.3 | M | todo |
| 11 | Full-resolution photos up to 50 MP (RAM-aware budget) | 7.1 | M | todo |
| 12 | Video trim with preview | 7.8 | M | todo |
| 13 | Portal photo presets (exam/KYC photo maker) | 7.2 | M | todo |
| 14 | Sign a PDF | 7.10 | M | todo |
| 15 | Instrumented smoke tests | 7.10 | M | todo |
| 16 | Hindi UI (strings.xml + values-hi) | 7.10 | M | todo |
| 17 | Organize PDF pages | 7.4 | L | todo |
| 18 | Document scanner upgrade | 7.7 | L | todo |

Hindi UI sits last among the M items so features added before it get translated in one pass;
the two L items after it add their strings in both languages.

## Notes

(Decisions and problems found along the way go here.)
