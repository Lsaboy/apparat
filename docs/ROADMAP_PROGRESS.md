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
| 2 | Video shrink to a target size (MB) | 7.9 | S | done |
| 3 | Protect PDF (add password) | 7.10 | S | done |
| 4 | Local crash log + Settings → Share crash log | 7.10 | S | done |
| 5 | CI on every push (unit tests + assembleDebug) | 7.10 | S | done |
| 6 | Recent results list | 7.10 | S | done |
| 7 | Baseline Profile | 7.10 | S | done |
| 8 | Page numbers / watermark for PDFs | 7.10 | S–M | done |
| 9 | Batch photo shrink | 7.6 | M | done |
| 10 | Compress PDF to a target size | 7.3 | M | done |
| 11 | Full-resolution photos up to 50 MP (RAM-aware budget) | 7.1 | M | done |
| 12 | Video trim with preview | 7.8 | M | done |
| 13 | Portal photo presets (exam/KYC photo maker) | 7.2 | M | done |
| 14 | Sign a PDF | 7.10 | M | done |
| 15 | Instrumented smoke tests | 7.10 | M | done |
| 16 | Hindi UI (strings.xml + values-hi) | 7.10 | M | done |
| 17 | Organize PDF pages | 7.4 | L | done |
| 18 | Document scanner upgrade | 7.7 | L | done |

Hindi UI sits last among the M items so features added before it get translated in one pass;
the two L items after it add their strings in both languages.

## Notes

(Decisions and problems found along the way go here.)

- **2 Video target MB:** the Gmail preset is 18 MB, not 25 MB, because attachments are base64-encoded
  and the encoded email counts toward Gmail's limit. Audio is passed through, so its bitrate comes off
  the budget first. Resolution drops to fit the bitrate (1080p at 5 Mbps or more, then 720p, 480p,
  360p) and never goes above the source. If the first encode lands over the target, it retries once at
  a lower bitrate, then gives up with a clear message. The button is disabled when the file is already
  under the target. Checked on the emulator: a 38 s 2.5 MB clip went to 1.4 MB for a 2 MB target, and
  a 1 MB target was refused with "needs at least 1.4 MB".
- **3 Protect PDF:** AES-256 through PdfBox's `StandardProtectionPolicy`. The owner password is a
  random 32-byte value nobody sees, so the print/copy restrictions can't be lifted with the open
  password. A PDF that already has a password goes through the password gate first and is decrypted
  before the new one goes on; the original file is never touched. Checked on the emulator: sparse.pdf
  protected with printing off opens in `pdfinfo` only with the new password and reports `print:no`;
  Charlie_locked.pdf (old password `secret`) came out openable with the new password and not the old.
- **4 Crash log:** `CrashLog` wraps the default uncaught-exception handler, appends an entry (time,
  app version, Android version, device, thread, stack trace) to `filesDir/crash_log.txt`, then
  passes the crash on to the previous handler so Android still closes the app as usual. The log
  stays under 64 KB by dropping the oldest entries whole. Settings → 05 // CRASH LOG shows how many
  crashes there are and when the last one happened, with Share (a cache copy named
  `apparat_crash_log.txt`, sent as text/plain) and Clear. Nothing leaves the phone unless the user
  shares it. Checked on the emulator with `adb shell am crash`: two entries recorded, the card read
  "2 crashes recorded. Last one: 30 Oct 2026, 00:46.", the share sheet opened, and Clear deleted the
  file and disabled both buttons.
- **5 CI:** `.github/workflows/ci.yml` runs `:app:testDebugUnitTest :app:assembleDebug` on JDK 17
  for every push and pull request. It needs no secrets, cancels an older run on the same branch,
  keeps the debug APK for 7 days, and uploads the test reports when something fails. Checked
  locally on a fresh clone with no `keystore.properties` or `local.properties`, which is what a
  runner sees: green. It hasn't run on GitHub yet because nothing has been pushed.
- **6 Recent results:** Home shows a RECENT RESULTS card under the shortcuts (only with no search,
  category or shared file, and only when there is something to show): the last outputs with tool
  name, type, size and age, tap to open, a share button, SHOW ALL past three, and CLEAR. Stored in
  prefs `recent_results` and, unlike the process-death restore, kept across a fresh launch. Entries
  drop off after 24 h (when the cache cleanup deletes the file anyway), when the file is gone, or
  past 10. Only single-file tools are recorded; Split PDF and PDF to images make several files.
  Checked on the emulator: Compress PDF on heavy.pdf, back to Home showed "Compress PDF · PDF ·
  5.3 MB · just now", tapping it opened the app chooser, and after force-stop and relaunch it read
  "6 min ago".
- **7 Baseline Profile:** a `:baselineprofile` test module drives a fresh install: confirms the
  appearance dialog, flings the tool list down and up, opens Compress PDF and goes back. The plugin
  merges the result into `app/src/main/generated/baselineProfiles/baseline-prof.txt` (checked in,
  ~670 Apparat rules incl. Home's LazyColumn and Recent results), and `profileinstaller` applies it on
  sideloaded installs too. Regenerate with `./gradlew :app:generateBaselineProfile` on an API 33+
  emulator after uninstalling Apparat (it installs a release-signed build, so a debug-signed one
  already there fails with INSTALL_FAILED_UPDATE_INCOMPATIBLE). The plugin's extra build types
  (`nonMinifiedRelease`, `benchmarkRelease`) get x86 ABIs so they run on the emulator.
  `automaticGenerationDuringBuild = false`, so CI and normal builds don't need a device. The emulator
  can't show the gain (about 80% janky frames either way, startup 1606 → 1522 ms), so check Home
  scrolling in the `preview` build on the S26.
- **8 Page numbers / watermark:** one tool, "Page Numbers & Watermark", with both features on one
  screen; turn on either or both. Numbers: six positions, three styles (1, 1 / 10, Page 1 of 10), a
  start number, and an option to leave a cover page blank (it still counts). Watermark: text, three
  sizes, three strengths, diagonal or straight, drawn on top at partial opacity so the page
  stays readable. Both use the built-in Helvetica, which only covers Western European letters, so Hindi,
  ₹ and emoji are refused with a message naming the characters; an embedded Devanagari font would add
  a few hundred KB and can come later. Rotated pages are handled by mapping the visible page onto the
  page's own coordinates (`visibleToUserMatrix`), so numbers land at the bottom as the reader sees it.
  A locked PDF goes through the password gate and the output has no password (the screen says so).
  Checked on the emulator: sparse.pdf numbered 1–10, "Page 3 of 10" with a diagonal CONFIDENTIAL
  watermark visible in `pdftoppm`; Charlie_locked.pdf (password `secret`) came out unencrypted with
  "Page 1 of 1".
- **9 Batch photo shrink:** a separate "Batch Photo Shrink" tool, so the single-photo Shrink screen
  stays simple. Pick up to 50 photos, choose one KB limit (presets or custom), optionally strip EXIF,
  and one background job shrinks them in order with "Shrinking i of n…" progress. Every photo is
  re-encoded with the same `shrinkToTargetKb` as single Shrink, so a photo already under the limit
  still comes out as a clean JPEG. Each row shows "old → new", or says it couldn't get that small, or
  why it couldn't be read; one summary line covers the batch. Save names are `<name>_shrunk.jpg`, with
  " (2)" added when two photos share a name. It isn't in Recent results or the process-death restore,
  since both expect one file. Sharing several photos into Apparat still opens Images to PDF.
  Checked on the emulator: docphoto, big50mp, gps_photo and photo at 100 KB came out at 95.7–98.7 KB
  (all under 100,000 bytes) with no GPS tags left.
- **10 Compress PDF to a target size:** Compress PDF has two modes, "Image quality" (as before) and
  "Target file size" (500 KB / 1 MB / 2 MB / 5 MB or a custom KB limit; 1 KB = 1000 bytes, the
  stricter reading portals use). It first re-compresses the images inside, gentlest first (150 dpi
  q0.6 down to 72 dpi q0.35), and stops early when a PDF has no images to shrink. If that isn't
  enough, every page is saved as a JPEG (150 dpi down to 50 dpi); raster steps predicted to land far
  over the limit (size grows with dpi squared) are skipped, so a long PDF isn't rendered six times.
  The result card says when pages became pictures (text no longer selectable) and when the copy lost
  its password. Replace Original only overwrites when the result fits and wasn't rasterized. A file
  already under the limit disables the button. When nothing gets under the limit, the smallest result
  is offered on an amber warning card ("Couldn't get under 10 KB. Smallest possible: …"); a result
  less than 2% smaller than the original is dropped with an error instead of offered. Checked on the
  emulator: mixed.pdf (13 MB) → 825.8 KB for 1 MB and 403.6 KB for 500 KB; heavy.pdf (5.5 MB, all
  vector) → 187 KB as pictures for 1 MB in about 60 s; mixed.pdf at 10 KB → amber card, 68.1 KB.
- **11 Full-resolution photos:** the decode budget now follows free memory instead of a fixed 24 MP:
  50 MP when a quarter of the phone's free RAM holds a 50 MP bitmap (4 bytes a pixel, divided by 3
  for headroom), never under 24 MP, and 12 MP on low-RAM phones. A caller's own limit still wins (PDF
  pages 9 MP, document scan 16 MP). Convert Image and EXIF Stripper catch `OutOfMemoryError`, retry
  once at 24 MP and add "Saved at about 24 MP because the phone ran low on memory." to the result; a
  second failure reads "Not enough free memory for this photo. Close other apps and try again."
  Shrink Image never goes past 4096 px, so it doesn't need the retry. The large-photo notice now
  stays quiet for trims under 5% (5950×8420 = 50.1 MP → 50 MP isn't worth a warning). Checked on the
  emulator (1.2 GB free): big50mp.jpg converted to PNG came out 5944×8412, where it used to be about
  24 MP; EXIF Stripper kept the JPEG at 5950×8420.
- **12 Video trim with preview:** the Trim screen shows the video (Media3 ExoPlayer in a 16:9 box,
  portrait video pillarboxed), a 10-frame thumbnail strip with the cut-away parts dimmed and a
  playhead, and a two-handle slider. The handles and the Start/Duration fields stay in sync (0.1 s
  steps, at least 0.1 s apart); the fields stay the source of truth. Dragging a handle shows that
  frame. Play runs the selection and stops at the end handle, then goes back to the start. Leaving
  the app pauses it. Checked on the emulator: cam_clip.mp4 trimmed 5–22.7 s came out 17.6 s
  (1.4 MB); play stopped at the end handle and went back to the start.
- **13 Portal photo presets:** new Portal Photo Maker tool (Photo & Image). Chips for Passport,
  PAN photo/signature, SSC photo/signature, UPSC photo/signature and IBPS photo/signature/thumb/
  declaration, from the official notices as of Oct 2026. The screen says sizes change between
  notices. Aadhaar is left out: its photo is taken at the enrolment centre. A crop frame with the
  preset's shape sits on the photo; drag to move it, pinch or the slider to resize, Reset to
  refit. Output is the exact pixel size as JPEG. The KB limits use the stricter reading: 1000 bytes
  a KB for the maximum, 1024 for the minimum. The highest quality that fits is picked; if even best
  quality is under the minimum (small signatures), comment segments pad the file to 1 KB over the
  floor (never past the maximum), and the result says the picture is unchanged. A small crop of a
  big photo gets upscaled, and the result warns about it. Custom presets (name, size, optional KB
  range) are validated, saved on the phone, and can be deleted. Checked on the emulator: Passport
  413×531 at 82,690 bytes; IBPS signature 140×60 padded to 11,264 bytes; a custom 300×400 10–40 KB
  preset at 59% frame came out 38,690 bytes; min-over-max is refused.
- **14 Sign a PDF:** new Sign PDF tool (PDF Tools). Draw the signature on a white pad (blue or black
  ink) or take a photo of it on paper: the paper's brightness is read from the photo, so grey or
  shadowed shots clean up to ink on a clear background; a photo with no clear signature is refused
  and the old one kept. The signature is saved on the phone for next time and can be removed. A
  preview of the chosen page shows where it goes: tap to place, drag the signature to move it, pinch
  to resize (10–60% of the page width); a one-finger drag elsewhere still scrolls. Options: every
  page, and today's date (dd/MM/yyyy) under it. Rotated pages get the signature upright. Locked
  PDFs open with their password and are saved without one, with a warning. Checked on the emulator:
  Bravo.pdf signed on all 3 pages with the date; Rotated.pdf page 2 upright; Charlie_locked.pdf
  opened with its password and saved unencrypted; a gradient photo refused; a grey-paper signature
  photo cleaned to clear ink; removal returns to the empty state.
- **15 Instrumented smoke tests:** `app/src/androidTest`. Every tool screen opens from its deep link
  and shows its title (27 routes, and the route list is checked against the home screen's tools);
  home search finds and opens Merge; the PDF and photo engines run on real files: merge then split,
  protect then unlock (wrong password noticed), sign every page, compress a scanned PDF, shrink a
  photo under 50 KB. 34 tests, all passing on the Pixel 7 API 34 emulator. They need a device, so
  CI doesn't run them: `./gradlew :app:connectedDebugAndroidTest` (it uninstalls the debug app
  afterwards).
- **16 Hindi UI:** every screen's text moved to `values/strings.xml` (plus plurals for counts) with a
  full `values-hi` translation in everyday Hindi (PDF, KB, MB and tool words people already use are
  kept in English). Settings has a Language choice (System / English / हिन्दी) in `AppLanguage`: on
  Android 13+ it's the system's per-app language (`LocaleManager`, `localeConfig` in the manifest);
  below that it's kept in prefs and applied by wrapping each context. Messages built away from the screen (range errors,
  previews) take a small `Strings` interface so unit tests can check them in English. Engine error
  text, PDF metadata and file names stay English on purpose. Search matches both the Hindi and the
  English names and keywords, so "merge" still finds PDF जोड़ें. Checked on the emulator in Hindi:
  Home, the theme dialog, Settings, Split PDF (hint, both range errors, "1 PDF फ़ाइल बनेगी", result
  card) and search. Not checked: switching language on Android 10–12. Known cosmetic issue: the
  letter-spaced labels and the brand font leave wide gaps between Hindi words (e.g. "खोज के नतीजे");
  letter spacing should be zero for non-Latin text.
- **17 Organize PDF pages:** new Organize PDF Pages tool (PDF Tools). Pages show as thumbnails in a
  three-column grid, drawn by `PdfRenderer` on IO into a small LRU cache, each with its page number
  and turn. Tap pages to select them (Select all / Clear); a bar at the bottom turns them left or
  right, moves them one place earlier or later (a selected block keeps its shape), or removes them.
  Buttons that would do nothing are greyed out: Remove when every page is selected, Earlier or Later
  when the selection is already at that end. Start over brings back the original order and turns.
  The run button stays disabled until something has changed. Pages are tracked by their place in
  the original, so a selection survives a move. The engine (`organizePdf`) rebuilds the page tree
  from the `PageOp` list and adds to each page's own rotation; removed pages are cleared so links or
  bookmarks to them don't carry them into the file. Locked PDFs go through the password gate and
  are saved without a password, with a note. Up/down moves for now; drag-to-reorder can come later.
  Checked on the emulator: Numbered6.pdf with page 6 removed, page 5 moved up two places and page 2
  turned right gave 5 pages in the order 1, 2, 5, 3, 4 with page 2 at 90° (`pdfinfo`, `pdftotext`);
  the greyed-out buttons, Start over, dark mode and Hindi all checked, plus a screen recording of
  selecting and clearing.
- **18 Document scanner upgrade:** the tool is now called Document Scanner. Corner handles have a
  24dp touch margin, and while one is dragged a magnifier shows the area under the finger; near the
  top edge it moves beside the corner instead of above it. Three scan styles: B&W (Bradley adaptive
  threshold), Grey and Colour (divide by the local paper brightness, then darken ink), with a
  Cleanup strength slider. Colour flattens each channel against its own local mean, so cream or
  tinted paper comes out white while blue ink and stamps keep their colour. The maths lives in
  `DocScan` (pure Kotlin, 13 unit tests, including a brute-force check of the sliding-window mean).
  The result card's duplicate preview is gone, and "Continue with…" offers Photos to PDF and Shrink
  Photo. Two app-wide fixes found while testing that, each in its own commit: a chain action's file
  now goes only to the tool it opens (the source tool, still on screen during the slide, used to
  take it), and going back from the chained tool keeps the source tool's file and result (its state
  used to be cleared as soon as it left the screen, not only when it was closed). Checked on the
  emulator: a tilted test page cropped and scanned in B&W came out 424 KB (93% smaller), sent to
  Photos to PDF and Shrink Photo, with back keeping the scan both times and closing the tool still
  clearing it.

### Suggestions (branch `suggestions`, one commit each; keep what you like)

- **Search ranking:** tools named for the search now come ahead of tools that only mention it.
  "portal" used to list Shrink Photo before Portal Photo Maker because both descriptions mention
  portals; "sign" now puts Sign PDF first. Ties keep the usual order. In Hindi an English search
  word never matches the Devanagari titles, so the order stays as before there.
- **Shrink Photo naming:** Home called it "Shrink Photo" and its screen "Shrink Image". Both now say
  Shrink Photo, matching Batch Photo Shrink and Portal Photo Maker. Hindi already used one name.
- **Recent results follow the language:** entries now store the tool id next to the title and Home
  looks the title up, so a result made in Hindi reads "Compress PDF" after switching to English (and
  the other way). The stored title is only used for an id no tool has any more. Entries saved in the
  old three-field format are dropped once, which is fine before release. Checked on the emulator:
  Compress PDF on heavy.pdf in Hindi, then the app locale set to English.
- **Custom preset form starts calm:** opening the form used to greet you with "Give the preset a
  name" in red before anything was typed. An untouched form now shows the grey KB hint, with Save
  still disabled; the error appears as soon as any box has text. Checked on the emulator.
- **Ink chips show the ink:** in the signature pad the picked chip fills with the PDF accent red,
  so "Blue" looked red. Each chip now carries a small swatch of its ink colour. Checked on the
  emulator with both inks picked.
- **Trim slider keeps up with the finger:** the handles were fed back the fields' tenth-of-a-second
  values on every move, so a quick drag stopped seconds short of where the finger let go. The slider
  now keeps its own unrounded position and only takes the fields' value when someone types in them.
  On the emulator a fast swipe ended 5.8 s short before and about 2 s short after (part of that is
  how adb injects swipes); slow drags land within touch slop. Playback, strip and lossless trim on
  cam_clip.mp4 rechecked.
- **Scanner scrolls to its result:** the crop preview fills most of the screen, so after Scan Document
  the result card landed below the fold and the run looked like it did nothing. It now scrolls the
  card into view once per new result, the way Organize does. Checked with a recorded Grey scan of
  scan-test-tilted-page.png (882 KB, −87%).
- **Test pass, new features (emulator, 2026-10-30):** Organize (reorder, rotate, remove, output
  checked page by page), the scanner (B&W, Grey and Colour, cropped and uncropped, Reset, Save to
  Downloads), portal presets, the signature pad, Trim and search were run again with screenshots
  and screen recordings. Hindi: Home, Recent results, the scanner (recorded scan, 792 KB, −88%) and
  Organize are all translated and the Organize toolbar fits. Dark mode: Home, Organize with the
  page toolbar, and a recorded scanner run (corner loupe, Reset, Colour scan 651 KB, −90%) all read
  well. No new bugs. Still open: the scanner has no automatic edge detection, and the red filled
  info icon on PDF screens reads a little like an error badge.

- **Indian languages finished (branch `suggestions`):** Malayalam and Punjabi join Bengali, Tamil,
  Telugu, Marathi, Gujarati and Kannada, one commit each (strings, `NATIVE_NAMES`, `locales_config.xml`).
  All eight are machine translations and need a native speaker's review. Urdu (RTL untested) and
  Odia are left out; `scripts/translations.py` can add them. Unit tests pass after each language.
- **Spot checks on the emulator (2026-10-31, partial):** Telugu, Malayalam and Punjabi Home and
  Punjabi Settings render with no clipped text (long tool titles in the Malayalam/Tamil grid end in
  an ellipsis, as in the other languages); the language dialog lists all 11 choices on screen;
  "Same as phone" after picking Punjabi clears the app locale and shows English; an app locale
  list `ta-IN,hi-IN` shows Tamil; scanner edge detection found the page on a cloth-and-objects
  photo and fell back to the full frame with the "couldn't find" note on a page-less wood photo;
  the blue info icon shows on Protect PDF in dark mode. **Not done in this run:** every tool end to
  end with output files pulled and inspected, and the Hindi WEBP label.

- **Language reviews and follow-ups (2026-10-31, branch `suggestions`):** wording review of all nine
  languages, one commit each (still machine work, not a native speaker's read). Fixes: the scanner no
  longer offers the last photo's edges on a new photo; monospace labels survive an unsupported phone
  language falling back to English; Malayalam "centre" no longer wraps mid-word; built-in portal
  preset names are translated.
- **Bugs found by end-to-end runs (scheduled run, 2026-10-31):**
  - Video and audio exports carried 393 KB of padding each (an M4A went from 504 KB to 111 KB).
    Lossless trim and WhatsApp shrink were re-run; ffmpeg decodes the results without error.
  - Shrink Photo made a JPEG bigger when it already fitted (48 KB at a 200 KB limit became 75.7 KB).
    It now keeps the original bytes, with GPS still removed. PNGs still convert to JPG.
  - Palette reported bucket corners, not real colours (flat `#DC3C28` showed `#D03020`). It now
    reports the average of each bucket, and the same photo shows `#DC3C28`.
- **Verified with output files pulled and inspected (emulator):** Extract Audio (M4A, WAV), Photos to
  PDF (reorder honoured), Shrink Photo (50 KB target gave 48 KB), Batch Shrink (3 photos under
  100 KB, no GPS), Portal SSC photo (350×450, 49 KB), Scanner (edges found; thin dark line along two
  page edges, minor), EXIF Strip (only 3 tags left, no GPS). Fresh install shows the theme picker,
  then the form-tool shortcuts. Instrumented tests 35/35 before the last three fixes; unit tests
  248/248 after them.
- **Not run by the scheduled run:** Convert Image, QR Studio with UPI, Hash Verifier, JSON and Base64,
  the Hindi WEBP label on screen, and the info icons in light and dark. Both emulators were restarted
  and then taken by another session's end-to-end and layout checks, and a third wouldn't fit in RAM.

## 2026-11-01: end-to-end test of the PDF tools, keyboard and layout fixes

Tested on the emulator, with outputs pulled and checked with `pdfinfo`, `pdftotext` and image dimensions.

- **Merge, Split, Organize, PDF to Images:** all pass, including a password-locked PDF. Merge reports a wrong password correctly. PDF to Images handled a 13 MB PDF at 300 DPI in 27 s with no crash.
- **Fixed:** Split and PDF to Images kept old results ready to save after the settings changed (`5ac132f`, `0d8fea6`).
- **Fixed:** the keyboard pushed the header under the status bar, cut off the focused field and left buttons out of reach, across all tools (`1cc5b40`). Rechecked on PDF to Images, Protect and QR Code Studio only.
- **Fixed:** QR chips no longer wrap mid-word, switches keep a 12dp gap, and the Malayalam Replace Original label fits. Checked in English, Tamil and Malayalam where relevant.
- **Open:** the home filter resets to ALL after leaving a tool. Translations still need a native speaker's review.
- **Remaining utilities, tested after the emulator freed up (2026-11-01):**
  - Convert Image: JPG to PNG is pixel-identical; JPG to WEBP keeps the size and looks close (mean
    difference under 2 of 255). PNG to JPG was not checked.
  - QR Studio: the saved UPI code decodes with ZXing to a correct `upi://pay` link, with `&` and spaces
    in the note encoded.
  - Hash Verifier: MD5, SHA-1, SHA-256 and SHA-512 match coreutils for a file, and MD5 and SHA-256 for
    text; right and altered hashes both get the correct verdict.
  - JSON: key order, `1.10` and a 20-digit number survive prettify and minify; errors give line and column.
  - Base64: encoding and decoding to a PNG file are correct. **Fixed:** invalid text decoded to junk
    bytes, and URL-safe text decoded wrongly in Standard mode. Unit tests 250/250.
- **Still not checked on screen:** PNG to JPG, the Hindi WEBP label and the info icons in light and dark.
  Another app's test took over emulator-5556 midway, so this run stopped using it.
- **1.6.0 (code 11) built, 2026-11-01:**
  - **Fixed:** the home filter stays after leaving a tool (`444f832`), and scanner sides are fitted to the page edge so no dark line shows (`409d47f`).
  - **Tests on final code:** unit 252/252, instrumented 35/35 on emulator-5556.
  - **Release build on the emulator:** filter kept, Compress PDF and Video Shrinker ran, scanner found the edges and scanned. No app crashes in the crash log.
  - **Not verified:** a real ARM phone, real camera photos and the ML tools on the release build. Translations still need a native speaker's review.
  - Bundle and notes: `update/Apparat-1.6.0.aab` (git-ignored), `update/PATCH_NOTES_1.6.0.md`.
