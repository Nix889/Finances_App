# Security & Privacy Specifications

This document describes how your financial data is kept safe within the app.

## 1. App Lockdown System
The app uses a dual-lock system (Pattern + Biometric) implemented in `MainActivity.kt`.

### Security Features:
- **Hashing**: The unlock pattern is never stored as an image or a list of dots. It is "Hashed" using a "Salt" (random string) in `PatternSecurity.kt`. This means even if someone gets the database, they cannot reverse-engineer your pattern.
- **Lockout Timer**: After 5 failed attempts, the app locks the user out for a period (starting at 30 seconds and increasing up to 5 minutes). This prevents "brute force" attacks.
- **Biometrics**: Uses standard Android BiometricPrompt (Fingerprint/Face) as a shortcut if the user has a pattern set.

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
- **Database Migrations**: When the app structure changes (e.g., you add a new column to the database), the `Migrations.kt` file ensures your existing data is safely moved to the new structure without being lost.
