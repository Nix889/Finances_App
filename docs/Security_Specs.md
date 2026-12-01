# Security & Privacy Specifications

This document describes how your financial data is kept safe within the app.

## 1. App Lockdown System
A privacy lock (pattern, recovery password, biometrics). All rules live in `domain/AppLock.kt` (`LockManager`, pure and unit-tested); the screens are in `ui/screen/LockScreens.kt` and `PatternLockScreen.kt`. It is a gate in front of the UI: the data is **not** encrypted with it.

### Security Features:
- **Optional**: on by default; Settings > "App lock" turns it off (after verification) or on again (new pattern and password).
- **Hashing**: the pattern and the recovery password are stored only as salted hashes (`util/PatternSecurity.kt`). A new pattern is drawn twice and a new password typed twice.
- **Recovery**: "Forgot pattern?" asks for the recovery password (at least 6 characters, available even during a wait) and lets the user draw a new pattern. **No data is erased from the lock screen.** If both are forgotten, the only way out is clearing the app's storage in Android settings, which also removes the copies kept inside the app (the ones in the backup folder stay). Installs that predate the password are asked to create one after unlocking.
- **Wait after wrong attempts**: from the 5th failure, 30 s doubling up to 5 minutes, never more. A reboot restarts the current wait instead of stretching or skipping it. The pattern and the password count separately. Strokes shorter than 4 dots are ignored.
- **Auto-lock**: immediately / 1 / 5 (default) / 15 / 30 minutes in the background. Rotating the screen does not count. A visit to a system file picker gets at least 2 minutes before locking. After unlocking, the user is back on the same screen with unsaved drafts intact.
- **Re-lock timer**: uses `SystemClock.elapsedRealtime()`, so changing the device clock does not bypass it; a reboot while away locks.
- **Biometrics**: Android BiometricPrompt (fingerprint, face or the device credential) as a shortcut; can be switched off. Once 3 days pass without using the pattern, the pattern is required again.
- **Erase all data**: only in Settings: verification (when the lock is on), typing `ERASE`, and a safety copy (`filesDir/safety-backups/before-reset-*.json`, skipped when there is no data) that must succeed first (`util/AppReset.kt`). Automatic copies and the chosen backup folder are kept.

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
**Automatic copies** (`domain/AutoBackup.kt`): when the app is left after the data changed, a full backup is written to the app's private storage (`filesDir/backups/`) and to the folder the user chose, if any. Each copy is read back before it counts. One copy per day is kept for the last 5 days; a much larger older copy is also kept while every recent one holds less than half its transactions. Empty data is never backed up. Copies are **not encrypted** and do not include the lock or the settings. Copies in the app's storage are lost on uninstall; only the chosen folder survives it, and it stays on the phone unless the user copies or syncs it elsewhere.

Settings can export a full JSON backup and a CSV of transactions to a location the user picks through the system file picker (no storage permission). **These files are not encrypted** and contain all financial data; the UI says so. Restoring a backup replaces all data after a confirmation, and first saves a copy of the current data in the app's private storage (`filesDir/safety-backups/`, newest three kept; also **not encrypted**, removed with the app's data); these copies, the automatic ones and the folder's can be restored from Settings. `FLAG_SECURE` and the app lock do not protect exported files.

Backup files are format version 6; older files still restore (transfers and balance checkpoints are normalised on read), files from a newer app are refused, and a file that the database would reject (for example a pot entry without its pot) is refused before anything is changed. Only full backups restore; the old single-month import was removed.
