# Atomic Mail for Android

A modern, open-source Android JMAP email client (Material 3 / Jetpack Compose) with **one-click `@atomicmail.ai` account creation** and **email + token/key sign-in**.

Forked from [tatelink/gridlink-mail](https://github.com/tatelink/gridlink-mail) (which is a fork of [Sterna Mail](https://codeberg.org/emon/sterna-mail)). Licensed under **GPL-3.0**.

---

## Download

Grab the latest signed APK from the [GitHub Releases](https://github.com/romangalaxys10-spec/atomicmail-android/releases) page:

- **Package ID:** `ai.atomicmail.client`
- **APK:** `AtomicMail-release.apk` (R8-minified, resource-shrunk, APK Signature Scheme v2)
- **Min Android:** 8.0 (API 26)
- **Target Android:** 16 (API 36), compiled against SDK 37

### Verify APK Signature

```bash
apksigner verify --verbose --print-certs AtomicMail-release.apk
```

Expected signer certificate SHA-256 digest:
```
6024e3080afb62ccce9b8716d0e1aae5571830e1d7330d4b4cd880a7cb1b41f6
```

---

## Features

- **1-Click `@atomicmail.ai` Account Creation**
  - Tap **Create & Add @atomicmail.ai** on first launch, in the Add Account screen, or directly from the account switcher drawer.
  - Uses Atomic Mail's documented PoW + JWT registration flow (`https://auth.atomicmail.ai`) with `utm_source=atomicmailmenu` and BouncyCastle `SCrypt` (`N=16384, r=8, p=1`).
  - Automatically generates a valid username (or accepts a custom 5–21 character username), saves the permanent `apiKey` encrypted via Android Keystore, caches the 1-hour session JWT, and auto-refreshes short-lived 2-minute JMAP capability JWTs in the background.
- **Add Accounts by Email & Token/Key**
  - **Atomic Mail API Key mode:** Sign in to existing `@atomicmail.ai` or custom-domain Atomic Mail inboxes created via the Atomic Mail dashboard.
  - **Generic JMAP Token mode:** Sign in to Fastmail, Stalwart, or any RFC 8620/8621 JMAP server with a Bearer API token and optional server URL (supports `/.well-known/jmap` autodiscovery).
- **Full Modern JMAP Email Client**
  - Multi-account support with unified inbox and slide-out account switcher drawer.
  - Material 3 UI with adaptive light/dark/OLED themes, swipe actions, threading, full-text search (Room FTS), scheduled send, snooze, drafts, attachments, and HTML rendering.
  - Optional CalDAV/CardDAV sync, OpenPGP integration (`openpgp-api`), S/MIME signature verification, and UnifiedPush support.
  - Still includes manual JMAP, IMAP/SMTP, and OAuth setup under **More options**.

---

## Architecture & Key Changes

| File | Purpose |
|------|---------|
| `core/data/src/main/kotlin/app/gridlink/core/data/mail/AtomicMailAuthClient.kt` | Atomic Mail `challenge` → `scrypt` PoW → `session` → `capability` client with in-memory session caching. |
| `core/data/src/main/kotlin/app/gridlink/core/data/mail/OAuthTokenRefresher.kt` | Delegates `atomicmail://auth.atomicmail.ai` token refreshes to `AtomicMailAuthClient.mintCapability`. |
| `app/src/main/kotlin/app/gridlink/ui/connect/AtomicSetupPanel.kt` | Reusable Material 3 composable for 1-click `@atomicmail.ai` creation and Email + Token/Key login. |
| `app/src/main/kotlin/app/gridlink/ui/connect/GridlinkSetupHost.kt` | First-launch onboarding wired to `AtomicSetupPanel`. |
| `app/src/main/kotlin/app/gridlink/ui/connect/ConnectScreen.kt` | In-app Add Account screen with `AtomicSetupPanel` at the top above standard providers. |
| `app/src/main/kotlin/app/gridlink/ui/connect/ConnectViewModel.kt` | `createAtomicMailAccount()` and `connectWithEmailAndToken()` flows using `addAccountThenPrime`. |
| `app/src/main/kotlin/app/gridlink/ui/gridlink/GridlinkMenu.kt` | Quick-action rows in the account drawer: **Create @atomicmail.ai (1-Click)** and **Add Email & Token/Key**. |
| `app/src/main/kotlin/app/gridlink/ui/AppNavHost.kt` | Wires drawer quick-create with a live progress/error dialog and automatic inbox refresh. |
| `libs/openpgp-api/src/main/java/org/openintents/openpgp/IOpenPgpService2.java` | Pure Java Binder stub replacing the `aidl` compilation step for ARM64/Termux builds. |

---

## Building from Source

### Prerequisites
- JDK 17+ (tested with OpenJDK 21)
- Android SDK `platforms;android-37.0` and `build-tools;37.0.0` (configured via `local.properties` `sdk.dir=...`)

### Signing Configuration
Create `keystore.properties` in the repository root (git-ignored):

```properties
storeFile=/absolute/path/to/atomicmail-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=atomicmail
keyPassword=YOUR_KEY_PASSWORD
```

If `keystore.properties` is absent, Gradle falls back to the local debug keystore.

### Build Release APK

```bash
./gradlew :app:assembleRelease --no-daemon
```

Output: `app/build/outputs/apk/release/app-release.apk`

### Building on Termux (ARM64)
`gradle.properties` includes `android.aapt2FromMavenOverride` pointing to Termux's native ARM64 `aapt2`, and `:libs:openpgp-api` uses a pre-generated Java Binder stub (`IOpenPgpService2.java`) with `aidl = false` so the build does not require an x86_64 `aidl` binary. If building on Linux x86_64/macOS/Windows, remove or override the `android.aapt2FromMavenOverride` line in `gradle.properties`.

---

## Security Notes

- Signing keystores (`*.jks`, `*.keystore`), `keystore.properties`, and `local.properties` are excluded via `.gitignore` and must never be committed.
- Atomic Mail API keys and JMAP tokens are stored encrypted using Android Keystore (`AccountStore` / `KeystoreCrypto`).
- No telemetry or analytics are included.

---

## Attribution & License

- **License:** [GNU General Public License v3.0](LICENSE)
- **Upstream Projects:**
  - [tatelink/gridlink-mail](https://github.com/tatelink/gridlink-mail)
  - [Sterna Mail](https://codeberg.org/emon/sterna-mail) by emon
- **Atomic Mail Protocol Reference:** [Atomic-Mail/atomic-mail-agentic](https://github.com/Atomic-Mail/atomic-mail-agentic)
