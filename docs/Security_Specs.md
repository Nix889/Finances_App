# Security & Privacy Specifications

This document describes how your financial data is kept safe within the app.

## 1. App Lockdown System
The app uses a dual-lock system (Pattern + Biometric) implemented in `MainActivity.kt`.

### Security Features:
- **Hashing**: The unlock pattern is never stored as an image or a list of dots. It is "Hashed" using a "Salt" (random string) in `PatternSecurity.kt`. This means even if someone gets the database, they cannot reverse-engineer your pattern.
- **Auto-lock**: configurable in Settings (immediately / 1 / 5 default / 15 / 30 minutes in the background). Opening a system file picker (export, import) is not counted as leaving the app (`util/ScreenLockGuard.kt`, 10-second window).
- **Change pattern**: Settings re-verifies the current pattern (same lockout counters) before accepting a new one.
- **Lockout Timer**: After 5 failed attempts, the app locks the user out for a period (starting at 30 seconds and increasing up to 5 minutes). This prevents "brute force" attacks.
- **Recovery**: "Forgot pattern?" performs a full local wipe (`util/AppReset.kt`) after double confirmation, since the hash cannot be reversed.
- **Re-lock timer**: uses `SystemClock.elapsedRealtime()`, so changing the device clock does not bypass it.
- **Biometrics**: Uses standard Android BiometricPrompt (Fingerprint/Face) as a shortcut if the user has a pattern set; can be switched off in Settings.

---

## 2. Sensitive Data Protection
- **Screen Privacy**: `window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, ...)` is enabled globally. This prevents:
    - Screenshots being taken of the app.
    - Screen recording software from capturing your balances.
    - The "App Switcher" (Recents) from showing a preview of your financial data.
- **UI Privacy Mode**: A toggle (stored in `LocalPrivacyMode`) allows you to quickly mask all dollar amounts with `••••`. This is useful if you are using the app in a public place.

---

## 3. Data Integrity
- **Rounding Precision**: The app uses `Double` for storage but treats it as a fixed-point decimal by calling `.round()` after every operation. This ensures that `$1.10 + $2.20` equals `$3.30` exactly, avoiding computer math errors like `$3.3000000000000003`.
- **Backups**: `android:allowBackup="false"`, so the database and preferences are not included in Auto Backup or `adb backup`.
- **Permissions & dependencies**: no `INTERNET` permission and no networking libraries; the app is fully local.
- **Release build**: minified and resource-shrunk, with ProGuard rules for Moshi.
- **Known gaps**: the Room database is **not encrypted at rest** (SQLCipher with a Keystore-wrapped passphrase is a planned follow-up), and money is stored as `Double`.
- **Database Migrations**: When the app structure changes (e.g., you add a new column to the database), the explicit migrations in `Migrations.kt` (schema v4 to v16 so far) ensure your existing data is safely moved to the new structure without being lost.

## 4. Backups and exports
Settings can export a full JSON backup and a CSV of transactions to a location the user picks through the system file picker (no storage permission). **These files are not encrypted** and contain all financial data; the UI says so. Restoring a backup replaces all data after a confirmation, and first saves a copy of the current data in the app's private storage (`filesDir/safety-backups/`, newest three kept; also **not encrypted**, removed with the app's data). `FLAG_SECURE` and the app lock do not protect exported files.

Backup files are format version 6; older files still restore (transfers and balance checkpoints are normalised on read), files from a newer app are refused, and a file that the database would reject (for example a pot entry without its pot) is refused before anything is changed. Only full backups restore; the old single-month import was removed.
