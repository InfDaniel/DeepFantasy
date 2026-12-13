# DeepFantasy Development and acceptance

[Simplified Chinese](../zh-CN/DEVELOPMENT.zh-CN.md) · **English**

[Technical architecture](ARCHITECTURE.en.md) · [Model prompt index](PROMPTS.en.md)

This page describes the development scope. For installation and the behaviour of the current release, the [main README](../../README.md) is authoritative. The release app no longer includes the offline AI samples. The simulated model is used for tests only.

Download the [Windows MSI](../../dist/DeepFantasy-0.0.1.msi?raw=true) or [Android test APK](../../dist/DeepFantasy-0.0.1-debug.apk?raw=true) and check the file against the [SHA-256 manifest](../../dist/SHA256SUMS.txt).

## Build

A Windows build machine needs JDK 21. Android additionally needs Android SDK Platform 35, Build Tools 35.0.0 and accepted SDK licenses. The repository ships a Gradle 8.13 wrapper. Builds use Kotlin 2.2.20, Compose Multiplatform 1.9.1, AGP 8.9.2 and AndroidX Bundled SQLite 2.5.2. Dependency lockfiles are delivered with the source.

```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
```

The script runs the host tests, produces the Windows runnable directory and MSI, builds the Android debug and release packages, and collects the installers with a SHA-256 manifest in `dist`. Tools prepared on this machine live in `.tools` and are not part of the source release. Other machines can set `JAVA_HOME` and `ANDROID_HOME`. The first build needs access to dependency repositories. To run the desktop development build on its own, use `.\gradlew.bat :desktopApp:run`.

The Android debug APK is signed with the build machine's debug certificate and is suitable for internal testing. The default release APK is unsigned. To produce a signed release, the publisher provides `DEEPFANTASY_KEYSTORE`, `DEEPFANTASY_STORE_PASSWORD`, `DEEPFANTASY_KEY_ALIAS` and `DEEPFANTASY_KEY_PASSWORD` in the current process, matching an existing keystore. Release credentials are kept by the publisher. The Windows MSI is currently not Authenticode-signed.

Only installable packages go into `dist`. Unsigned Android releases stay in `androidApp/build/outputs/apk/release/`. When publishing a new build, update the download links and the file exceptions in `.gitignore`, then include the installers and matching checksums together.

## Verification

```powershell
.\gradlew.bat :host:test
.\build.ps1 -LocalTestModel 'qwen3:1.7b'
.\verify-build.ps1 -LaunchDesktop
```

Regular tests use real SQLite, a controllable clock, fixed randomness and temporary data directories. The TLS integration case starts a real host on the loopback address, verifies the host public key fingerprint and lets an independent client join the room. The optional model test uses `http://127.0.0.1:11434/v1` and sends only original test story material. It verifies that two players submit actions, that the fate draw happens, that model usage is recorded and that the next round is published. JUnit XML is written to `host/build/test-results/test`.

## Source layout

| Module | Responsibility |
|---|---|
| contracts | Fixed protocol, JSON Schema validation, host and client SQL migrations |
| domain | Worlds and characters, creative prompts and interface resources in ten languages, budgeted context assembly |
| host | SQLite single-writer transactions, model queue, visibility, rounds, fixed branches, votes, TLS host |
| client | Identity-scoped cache, command outbox, storage migration, document export, shared Compose UI |
| desktopApp | Windows entry, DPAPI, system file dialogs, PDF fonts and installer |
| androidApp | Android entry, Keystore, document picker and PDF output |

## Current delivery boundaries

This version delivers an installable core story loop. The formal protocol file lists 102 operations, 29 of which have handlers. See [contract versus implementation](ARCHITECTURE.en.md#34-contract-versus-implementation) for the mapping. Which operations are wired should be judged by the actual handlers and integration tests. The following items still affect full product acceptance.

- The local network currently uses invitation links and direct connections to a fixed address. Nearby service discovery, router-less hotspots, Android foreground hosting and background keep-alive, automatic recovery after an address change, and acceptance with four real devices alternating between Windows and Android hosts are still pending.
- The multiplayer core covers the opening, private viewpoints, actions from the whole room, staged draws and the ending vote. Approval for joining mid-story, retirement and host handover, AI-controlled players, the public screen and chat collaboration still need full implementation.
- Story settlement currently supports the sample's password, contest and limited fact writes, plus fixed script branches. General inventory, life-and-death, time and milestone reduction for open worlds, long-term status updates, natural closure and fast-forwarding when there is no opportunity to act do not yet cover every rule.
- Long-story context is currently read by reader grant and at a frozen boundary, using full-text search, recent text and sourced stage digests. Real-model quality over a thousand rounds in multiple languages, cache savings, long-term cost and latency all need further measurement.
- Self-written worlds, short text import and personal-view export are wired. EPUB, DOCX and PDF parsing for long novels, author script publishing, cross-deployment world packages and a full restore package are still to be implemented. Export formats also need cross-device checks for Chinese fonts and long-document layout.
