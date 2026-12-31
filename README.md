# Note — Android Notes & Journal

An offline-first Android notes app with Arabic and English interfaces.

## Current features
- Arabic RTL and English LTR interface with live language switching.
- Notes, journal entries and task lists.
- Autosave to IndexedDB (with a legacy localStorage migration path).
- Search across titles, note text, categories and task text.
- Pinned notes, favorites, categories, archive and trash.
- Sort by recent, oldest or title.
- Note color, app accent color, dark mode and adjustable text size.
- Task priority, completion progress and due reminders.
- Android notifications with reminder restoration after device reboot.
- Photo attachments with device-side resizing/compression.
- Voice recording attachments.
- Android print flow for Save as PDF.
- Share notes, import backups and save JSON backup files.
- Optional app PIN using salted PBKDF2-HMAC-SHA256 verification.
- Optional biometric/device-credential unlock when supported by the device.

## Project structure
- `app/src/main/assets/index.html`: bilingual app interface and local data layer.
- `app/src/main/java/com/note/journal/MainActivity.java`: Android WebView host and native integrations.
- `app/src/main/java/com/note/journal/ReminderReceiver.java`: notifications and reboot reminder recovery.

## Build requirements
- Android Studio with Android SDK 35.
- JDK 17.
- Android Gradle Plugin 8.7.3 / Gradle 8.9.
- Network access during the first Gradle sync to resolve AndroidX Biometric.

Open this repository in Android Studio to sync the Gradle project. The APK and tests have intentionally not been run; they require the owner's approval.

## Data and privacy notes
- Notes and attachments are stored locally on the device in the app's private WebView storage.
- The PIN protects the app's user interface; it does not encrypt the local notes database.
- Back up important data using Settings → Export backup.
- Reminders are device-local and depend on notification permission and Android background scheduling.
- There is no cloud synchronization in this version.
