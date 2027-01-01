# Note — Android Notes, Journal & Tasks

An offline-first Android productivity notebook with Arabic and English interfaces. The active user interface is being migrated to native Kotlin and Jetpack Compose; the legacy WebView is retained only as a one-time encrypted-data migration bridge.

## Native Android interface migration (in progress)
- `nativeapp/NativeNoteActivity.kt` is now the launcher and contains native Compose screens for home, notes, tasks, notebooks, calendar, subscribers, and settings.
- Subscriber records, note/task lists, multi-page notebooks, camera/gallery ledger OCR, image/audio attachments, Arabic voice dictation, reminders, PIN protection, encrypted backup/restore, CSV export, and RTL PDF export are being moved into native Android components.
- `MainActivity.java` and the HTML/CSS/JavaScript assets remain only as an internal bridge to export and import the old encrypted local database on the first native launch. The legacy database is not deleted by migration.
- The native conversion is not yet build-verified or device-tested. Do not treat the current `main` source state as a released APK until an authorized build and device validation are completed.

## Features in the legacy and native implementations
- Arabic RTL and English LTR with live language switching.
- Refreshed responsive home screen and a unified side drawer for notebooks, subscriber records, calendar, notes, tasks, favorites, archive, trash, and settings.
- Localized Android home-screen quick-note widget.
- Monthly calendar with day-based note and reminder filtering.
- Optional daily, weekly, and monthly repeating reminders, restored across device restarts.
- Reminder notifications open the corresponding note directly after unlocking, when app lock is enabled.
- App PIN protection also shields app screenshots and recent-task previews while the app is in the background.
- Reminder permissions are checked before scheduling; saved reminders are re-armed when permission is later enabled, and monthly repeats retain their intended day across short months.
- Notes, daily journal entries, and task lists.
- Separate notebooks with multiple ordered pages, paper-style writing area, autosave, text export, and PDF printing.
- Subscriber register for field electricity-service work with responsive mobile cards, searchable records, direct dialer links, active/disconnected status, amounts, accumulated balances, required work/items, notes, and CSV export.
- Scan a printed Arabic subscriber ledger using the camera or image picker. On-device OCR uses landscape normalization, word positions, confidence filtering, and printed header matching to reconstruct table rows; the handwritten notes column is ignored. Extracted rows are reviewed before saving, duplicate phone numbers are skipped, and signed arrears are preserved.
- Starter templates for blank notes, daily journals, meetings, study notes, ideas, and tasks.
- Automatic local saving in IndexedDB, plus migration from the earlier localStorage store, served from a secure local HTTPS origin via WebViewAssetLoader.
- Local database encryption at rest using AES-GCM with an Android Keystore-managed key; a protected recovery screen avoids overwriting data when decryption fails.
- Legacy unencrypted localStorage data is migrated into encrypted IndexedDB storage on first successful open.
- Debounced autosave with a final flush when Android backgrounds the app; backup restoration waits for the IndexedDB write to complete.
- Search across titles, text, categories, and task items.
- Category chips, pinned notes, favorites, archive, trash, and permanent deletion.
- Sorting by newest, oldest, or title.
- Note colors, app accent colors, dark mode, and adjustable text size.
- Task priorities and completion progress.
- Upcoming reminders delivered by Android notifications, with recovery after device reboot.
- Photo attachments resized on-device.
- Voice recordings attached to notes.
- Arabic/English speech-to-text input through the device's speech recognizer.
- A touch drawing pad that saves sketches as note attachments.
- Android print flow for printing or saving a note as PDF.
- Receive shared text and one or multiple shared images from Android Sharesheet as new notes or attachments.
- Export task lists as CSV for spreadsheet apps.
- Share notes, export individual plain-text files, and export the full notebook as a single text file.
- Print one note or the complete notebook to PDF using Android's print service.
- Export portable backups encrypted with PBKDF2-SHA256 and AES-256-GCM; restore them on another device using the backup password. Older plain JSON backups remain importable.
- Optional app PIN with salted PBKDF2-HMAC-SHA256 verification, confirmation, current-PIN checks when changing/removing, attempt delays, and automatic lock on backgrounding.
- Forgotten-PIN recovery requires a password-encrypted portable backup; a plain JSON file cannot bypass the app lock.
- Storage limits and attachment-count limits provide feedback before the local encrypted notebook grows too large.
- Individual note locks using the app PIN; locked note text is hidden from previews and bulk text/PDF exports.
- Optional biometric or Android device-credential unlock when supported.
- Changing or removing an existing PIN requires the current PIN; new PIN entry is confirmed.
- Native status and navigation bars follow the selected theme.

## Project structure
- `app/src/main/assets/index.html`: lightweight app shell and restrictive offline Content Security Policy.
- `app/src/main/assets/app.css`: responsive themes, layouts, and shared component styles.
- `app/src/main/assets/app.js`: bilingual UI, editor, templates, navigation, and local data layer.
- `app/src/main/java/com/note/journal/nativeapp/NativeNoteActivity.kt`: native Android launcher and Compose screens; subscriber scan, editor, notebooks, calendar, settings, reminders and migration handoff.
- `app/src/main/java/com/note/journal/nativeapp/NativeDatabase.kt`: encrypted Room/SQLCipher storage for subscribers, notes and notebooks.
- `app/src/main/java/com/note/journal/nativeapp/NativeBackupManager.kt`: encrypted export and restore compatible with the legacy backup format.
- `app/src/main/java/com/note/journal/nativeapp/LedgerOcrEngine.kt`: on-device Arabic/English table OCR.
- `app/src/main/java/com/note/journal/MainActivity.java`: internal legacy WebView bridge used only to export encrypted old data during one-time migration.
- `app/src/main/res/xml/note_file_paths.xml`: private cache access for camera scans.
- `app/src/main/java/com/note/journal/ReminderReceiver.java`: notification delivery and reboot recovery.
- `app/src/main/java/com/note/journal/ReminderSchedule.java`: shared recurrence rules for reminders.
- `app/src/test/java/com/note/journal/ReminderScheduleTest.java`: reminder recurrence unit tests.
- `scripts/test-ui.mjs`: Node tests for data normalization, CSV escaping, and encrypted backup.
- `app/src/main/res`: redesigned notebook-and-ribbon launcher icon, Android 13 monochrome icon, app theme, and localized Android app name.

## Build requirements
- Android Studio with Android SDK 35.
- JDK 17.
- Android Gradle Plugin 8.7.3 and Gradle 8.9.
- AndroidX WebKit asset loading keeps the offline UI on a stable local HTTPS origin.
- Network access during build to resolve AndroidX libraries and download the Arabic OCR model into the generated APK assets. Runtime OCR processing is local and does not upload the scanned page.

Open the repository in Android Studio and sync the Gradle project. The GitHub Actions workflow validates embedded JavaScript, runs Node-based data/security tests, runs Android/JUnit unit tests, runs Android Lint, builds and verifies an APK, and uploads the artifact. It runs on pushes to `main` and can also be started manually. To create repeatable signed updates, configure the repository Actions secrets `NOTE_KEYSTORE_BASE64`, `NOTE_KEYSTORE_PASSWORD`, `NOTE_KEY_ALIAS`, and `NOTE_KEY_PASSWORD`; the workflow then builds a signed release APK. Without these secrets it creates a debug APK, which is for development only. CI does not replace installation and smoke testing on a physical device or emulator.

## App package and signing
- The Android package ID remains `com.note.journal`; version 1.3.0 uses versionCode 4.
- The previously issued 1.1.0 APK was signed by a temporary GitHub-runner debug key whose private keystore was not retained. Android cannot accept a differently signed APK as an in-place update, and the private key cannot be recovered from the APK certificate.
- For the one-time move from that 1.1.0 APK, export an encrypted backup, uninstall the old app, install the new APK, then restore the backup inside Note. Notebook, subscriber, and note data are included in the encrypted backup; the app PIN is not.
- For future upgrades, create and keep a private release keystore securely, encode it as Base64 into `NOTE_KEYSTORE_BASE64`, and add its password and alias in the other three GitHub Actions secrets above. Never commit the keystore or its passwords to the repository.

## Subscriber scan accuracy
- Subscriber register scans are normalized to landscape when a landscape ledger is photographed vertically. Blue/purple pen marks are filtered from the temporary OCR image before grayscale/contrast enhancement; the original page remains unchanged.
- On-device Tesseract uses Arabic and English language models with page-layout analysis. OCR word bounding boxes and per-word confidence scores group recognized text by the printed table's row and column headings. The parser maps name, mobile number, region, arrears, amount, and required total into their corresponding subscriber fields instead of treating each OCR text line as one record.
- The dedicated handwritten notes column is intentionally excluded. If its heading is unreadable, the expected left notes margin is still excluded. Low-confidence tokens are filtered; this reduces handwritten marks and pen annotations, but cannot guarantee that every handwritten mark elsewhere on the page will be rejected or that every printed character will be read perfectly.
- Rows with a readable name or other printed values but a missing/uncertain phone number are still shown in the review list unchecked, so they can be corrected rather than silently omitted. Every extracted record remains editable in the review screen before saving. Check the name, phone number, region, and all three financial columns against the original page. Nine-digit Palestinian mobile numbers printed without their first zero are normalized to the local 10-digit form for dialing and duplicate detection. Negative arrears values are preserved.
- Scanned images are processed locally and are not uploaded by the app. The temporary camera image is stored in the app's private cache and deleted after recognition.

## Data and privacy
- Notes and attachments are stored locally in the app's private WebView storage.
- The local database is encrypted at rest with an Android Keystore key. App and individual-note PINs additionally control UI access.
- Subscriber records and notebook pages are stored in the same encrypted local database and included in encrypted portable backups. Portable backups are encrypted with a separate password; keep that password safe because it is not stored by the app.
- Use Settings → Export backup to save important data.
- Reminder delivery depends on Android notification permission and the operating system's background scheduling.
- This version has no cloud synchronization.
