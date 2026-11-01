# Apparat 1.6.0

- Version code: 11
- Version name: 1.6.0
- File: `Apparat-1.6.0.aab`
- SHA-256: `30e7961a2ea141609c143d9885467c2282d529e87c42e459a1a766b93bf837c4`
- Package: `com.omniforge.apparat`
- Signed with the release key (CN=Vedant Sharma, OU=Apparat).

## Play Console release notes (paste into "What's new", under 500 characters)

```
<en-US>
• Now in Hindi and 8 more Indian languages
• Document Scanner finds the page edges for you
• New PDF tools: sign, organize pages, password protect, page numbers and watermark
• Shrink PDFs, photos and videos to a size you choose
• Photo presets for government and exam portals
• Trim videos with a preview
• Recent results on the home screen
• Many fixes
</en-US>
```

## Full notes

### New
- **Indian languages:** Hindi, Tamil, Bengali, Telugu, Marathi, Gujarati, Kannada, Malayalam and Punjabi. The app follows the phone's language.
- **Document Scanner:** finds the page edges automatically, and you can drag a corner to adjust them.
- **PDF tools:**
  - Sign a PDF
  - Organize pages
  - Protect a PDF with a password
  - Add page numbers and a watermark
  - Compress a PDF to a target size
- **Photos:** portal photo presets, and shrinking several photos to a size limit at once.
- **Video:** trim with preview, and shrink a video to a target size in MB.
- **Home:** a list of recent results. New installs lead with the paperwork tools, and search puts tools named in the query first.
- **Settings:** a local crash log that you can choose to share.

### Improved
- **Large photos:** full-resolution photos up to 50 MP.
- **Startup:** a Baseline Profile is now included.

### Fixed
- **Home:** the chosen filter stays after you leave a tool.
- **Scanner:** the thin dark line along the page edges is gone, and a new photo no longer gets the last photo's edges.
- **Video:** exported files no longer carry 393 KB of padding.
- **Shrink Photo:** keeps a JPEG that already fits the target size.
- **PDF compress:** a saving under 1% is no longer reported as a success.
- **Split and PDF to Images:** old results are hidden when the settings change.
- **Base64:** invalid input is rejected and URL-safe text decodes correctly.
- **Palette:** reports the true colour.
- **Layout:** tool screens stay usable with the keyboard open, QR chips no longer wrap mid-word, and long labels keep a gap from their switches.
- **Chain actions:** the file now reaches the tool they open, and a tool keeps its state while another is open on top.

### Before promoting from closed testing
Test these on a phone:
- **Release build:** it has only run on an x86_64 emulator through ARM translation, never on a real ARM phone.
- **Scanner:** real camera photos of real documents. Only generated test images have been used so far.
- **Translations:** these are machine translated and need a native speaker's review, especially Hindi, the main audience.
- **Not checked on screen:** PNG to JPG, the Hindi WEBP label, and the info icons in light and dark.
- **Release build tools not run:** the ML tools. Compress PDF, Video Shrinker and the scanner were run on the release build.

### Known
- Play will still warn about native debug symbols. This is harmless: the native code comes from prebuilt libraries, not from Apparat.
