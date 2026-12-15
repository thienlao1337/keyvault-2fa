# KeyVault 2FA

An offline-first TOTP authenticator for Android, written in 100% Kotlin with Jetpack Compose.

Add accounts by scanning `otpauth://` QR codes or typing a Base32 setup key. Secrets are encrypted
at rest with a non-exportable Android Keystore key, the app sits behind a biometric / device-credential
lock, and screenshots and recents previews are blocked.

> Status: work in progress. The vault, app lock, QR scanner and manual entry are implemented.
> Encrypted backup export/import (`.kv2fa`) exists in the domain layer; its Settings screen is next.

## Features

- **Live vault**: codes follow the system clock, with a Canvas countdown ring that turns red in the
  last 5 seconds, plus search, tap-to-copy and delete with confirmation.
- **Add accounts**: CameraX + ML Kit QR scanner (bundled model, works offline) or manual entry with
  real-time validation.
- **App lock**: `BiometricPrompt` with PIN / pattern / password fallback, required on cold start and
  after a configurable background timeout.
- **Security**:
  - AES-256-GCM per-record encryption via `AndroidKeyStore`, with a unique IV per record.
  - `FLAG_SECURE` on the app window.
  - Copied codes are flagged as sensitive in the clipboard.
  - Android backup and device-to-device transfer are disabled.
- **Own TOTP engine**: RFC 4226 / RFC 6238 and RFC 4648 Base32 in pure Kotlin, with no OTP libraries.

## Architecture

| Module | What it contains |
|---|---|
| `:domain` | Pure Kotlin/JVM: models, Base32, HOTP/TOTP, `otpauth://` parser, validation, PBKDF2 + AES-GCM backup codec, repository interfaces, use cases. |
| `:app` | Android: Room, Keystore cipher, DataStore, Hilt (KSP only), app lock, Compose UI (MVVM + unidirectional data flow, type-safe Navigation). |

## Build

Requirements:

- JDK 17 or newer
- An Android SDK with platform **android-37.2**. The latest AndroidX releases require compiling
  against 37.1+. `minSdk` is 26 and `targetSdk` is 35.

Build a debug APK:

```bash
./gradlew :app:assembleDebug
```

Run the unit tests (JUnit 5):

```bash
./gradlew :domain:test :app:testDebugUnitTest
```

Run lint:

```bash
./gradlew :app:lintDebug
```

The domain tests check TOTP against the RFC 6238 Appendix B vectors and HOTP against the RFC 4226
Appendix D vectors. They also cover Base32 edge cases, `otpauth://` parsing and backup round-trips,
including wrong-password and tampering failures.
