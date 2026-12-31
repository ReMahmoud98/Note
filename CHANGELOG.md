# Changelog

## 1.3.0 — Responsive field register and Arabic scan import

- Replaced the very wide subscriber table on phones with responsive subscriber cards so key details and actions fit the screen.
- Made subscriber phone numbers open the Android dialer with the number filled in; the user still chooses whether to place the call.
- Added camera capture and gallery selection for paper subscriber registers.
- Added offline on-device Arabic OCR using Tesseract4Android and a packaged Arabic language model.
- Added an editable import-review screen, Arabic/Persian digit normalization, amount/name/phone suggestions, and duplicate-phone checks before saving.
- Improved small-screen scrolling, safe-area spacing, wrapping action buttons, keyboard-friendly forms, and accessible focus indicators.
- Kept package ID `com.note.journal`; versionCode is now 4 and versionName is 1.3.0.


## 1.2.0 — Subscriber details, new identity and update signing

- Added dedicated “Required” and “Notes” fields to every subscriber record, with Arabic and English labels, search, edit, persistence, encrypted backup inclusion, and CSV export.
- Kept older subscriber data compatible by migrating missing fields to empty values and limiting their lengths.
- Reworked the launcher icon into a layered notebook-and-ribbon mark, with a matching Android 13 monochrome themed icon.
- Increased tap targets and refined input, card, table, and form sizing and shapes.
- Kept the package ID `com.note.journal`; versionCode is now 3 and versionName is 1.2.0.
- Added secure persistent release-signing support through GitHub Actions secrets and APK signature verification.
- The old 1.1.0 debug APK was signed using an ephemeral runner key; a one-time backup/uninstall/reinstall/restore transition is required, after which future upgrades must use the same configured signing keystore.

## 1.1.0 — UI, reliability and verification

- Redesigned the mobile home screen and introduced a unified side drawer with active navigation states.
- Improved responsive spacing, cards, buttons, inputs, theme colors, launcher artwork, home-screen widget, and native system-bar colors.
- Split the WebView UI into dedicated HTML, CSS, and JavaScript assets for cleaner maintenance and direct syntax testing.
- Added a restrictive offline Content Security Policy, enabled Android WebView Safe Browsing, disabled WebView debugging, and explicitly disabled cleartext network traffic.
- Centralized daily, weekly, and monthly reminder recurrence rules and added Java unit tests for date handling, month-end dates, and leap years.
- Added Node tests for data normalization, duplicate-ID handling, subscriber amount validation, CSV formula protection, and encrypted backup round trips.
- Updated Android version metadata to 1.1.0 (versionCode 2) and enabled CI checks/builds on pushes to `main`.

## 0.3.0 — Navigation and visual refresh

- Replaced the crowded top-row navigation buttons with a unified side drawer for home, notebooks, subscribers, calendar, notes, tasks, favorites, archive, trash, and settings.
- Added the side-menu control to the main screen and secondary screen headers, with active-section highlighting and Android back-button dismissal.
- Refreshed the mobile home screen, typography, buttons, search field, statistics cards, notebook cards, subscriber table, and modal styling.
- Added matching Arabic and English labels while retaining the existing stored note, notebook, and subscriber data structures.

## 0.2.0 — Notebooks and subscriber register

### Notebook
- Added a separate notebooks area with multiple notebooks and ordered pages.
- Added a paper-style writing surface, page titles, automatic saving, plain-text export, and PDF printing.

### Subscriber register
- Added subscriber records with full name, address, mobile number, amount, accumulated balance, and active/disconnected electricity status.
- Added one-row-per-subscriber horizontal table, search, status filters, editing, quick status changes, and CSV export.
- Included subscriber records and notebook pages in local encrypted storage and portable backups.

### Build status
- Changes committed to `main`.
- Debug APK successfully assembled on 2026-12-31 from source commit `744e2348d4320952594156211c92f0c046c490a4`.
- Embedded JavaScript syntax check passed; Android Lint passed.
- Android unit-test task completed with `NO-SOURCE` because no unit-test source files are currently defined.
- APK artifact `Note-debug-apk` was uploaded successfully; physical-device/emulator runtime testing remains outstanding.
- At that milestone the APK workflow was manual-only; the current workflow also runs on pushes to `main`.

## 0.1.0 — Initial development milestone

### Readiness fixes
- Fixed a malformed CSV safety expression that prevented the UI script from parsing.
- Added durable IndexedDB completion handling for backup restoration.
- Preserved the original day for monthly reminders across short months and reboot.
- Re-schedule saved reminders after notification permission is enabled.
- Improved Android file-picker cancellation and single-activity handling for reminder/share intents.

### Notes and organization
- Arabic and English interface with RTL/LTR layouts.
- Notes, journals, task lists, templates, category tags, pinned notes, favorites, archive and trash.
- Search, calendar, date filtering and task CSV export.
- Adjustable text size, light/dark mode and custom accent colors.

### Capture and sharing
- Photo and voice attachments.
- Touch drawing pad and Arabic/English speech-to-text.
- Receive shared text and images from Android apps.
- Home-screen quick-note widget.

### Reminders and export
- Android reminders with daily, weekly and monthly recurrence.
- Reminder recovery after reboot and direct links to the relevant note.
- Text export, PDF printing, encrypted portable backup and legacy JSON import.

### Privacy
- AES-GCM encryption for local data using Android Keystore.
- Optional PIN and biometric/device-credential unlock.
- Individual note locks and background screenshot protection.
- Encrypted-backup recovery for forgotten PINs.

### Build status
- Manual-only GitHub Actions APK workflow is configured for the `main` branch.
- No APK build or project tests have been run yet. They remain pending explicit owner approval.
