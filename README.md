<p align="center"><img src="docs/assets/icon.png" width="80" alt="DeepFantasy" /></p>
<h1 align="center">DeepFantasy</h1>
<p align="center"><strong>Build a world. Become someone in it. Discover what happens next.</strong><br />An AI-assisted interactive fiction workspace for Windows and Android.</p>

<p align="center">
English · <a href="READMEs/README.zh-CN.md">简体中文</a> · <a href="READMEs/README.zh-TW.md">繁體中文</a> · <a href="READMEs/README.ja-JP.md">日本語</a> · <a href="READMEs/README.ko-KR.md">한국어</a> · <a href="READMEs/README.es-ES.md">Español</a> · <a href="READMEs/README.tr-TR.md">Türkçe</a> · <a href="READMEs/README.ru-RU.md">Русский</a> · <a href="READMEs/README.fr-FR.md">Français</a> · <a href="READMEs/README.de-DE.md">Deutsch</a>
</p>

<p align="center">DeepFantasy brings world building, character creation and playable fiction into one local workspace. Explore an everyday drama, a historical adventure, a speculative future or a world of your own. Each player creates a character inside a shared setting, then makes choices from their own perspective.</p>

<p align="center"><strong>Version 0.0.1 · Windows x64 · Android 12+ · 10 interface and story languages</strong></p>

<p align="center"><strong><a href="dist/DeepFantasy-0.0.1.msi?raw=true">Download for Windows (MSI)</a> · <a href="dist/DeepFantasy-0.0.1-debug.apk?raw=true">Android test build (APK)</a></strong> · <a href="dist/SHA256SUMS.txt">SHA-256</a></p>

<p align="center"><a href="#get-started">Get started</a> · <a href="#world-creation">World creation</a> · <a href="#languages">Languages</a> · <a href="#build-and-verify">Build</a> · <a href="CONTRIBUTING.md">Contribute</a> · <a href="CHANGELOG.md">Release notes</a></p>

<p align="center"><img src="docs/assets/create.png" alt="The creation workspace" width="800" /></p>

## What you can do

- **Choose your starting point.** Create with AI, import TXT/Markdown, write a setting or reuse a saved world from one creation screen.
- **Build worlds with context.** Generation covers daily life, history, rules, interests and an opening with concrete choices. Each request draws fresh inspiration. Recent worlds and drafts stay local for duplicate checks.
- **Create characters separately.** Every player writes or randomly generates an editable character with a name, background and personality. AI characters are grounded in the shared world. Reuse one world with different casts.
- **Play solo or together.** Host a local-network room for up to four players. Characters have private viewpoints; all seated players must confirm their characters before the host starts.
- **Read comfortably.** Scroll through earlier passages, load older history, use focused reading and adjust text size, spacing and interface density.
- **Bring your model.** Configure compatible cloud providers, gateways or a local model server, verify the connection and inspect recorded token usage.
- **Keep your stories.** Reopen local saves, manage worlds and export permitted story history. Completed stories support TXT, Markdown, HTML, DOCX, PDF and JSONL; cached offline exports support TXT/Markdown.

## Get started

1. Download the Windows MSI or Android test APK above. Check its SHA-256 against the linked list, then open the file to install DeepFantasy.
2. Open **Settings → Model connections**. Select a provider, check the API type and base URL, enter a model ID and credentials if required, then verify. The probe sends one test input. JSON output is required; multiplayer conflict resolution also uses tool calling.
3. Choose **New story**, select the story language and one of the four world sources. For AI generation, optionally choose one story type and one mood. Preview and edit the title, setting and opening, or regenerate with the same preferences. Then set the player count and optional turn time.
4. In the lobby, read the background, write or choose **Random character with AI**, edit the draft and confirm. For multiplayer, share the invitation on the same local network. The host starts after everyone seated is ready.
5. Submit what your character attempts, or hesitate and let the scene develop. Continue from the library later.

**A connected model is required for AI creation and continuation.** Release builds do not contain the offline response generator. The first launch opens a four-step guide. You can reopen it from Settings → General → Help. Generate or import worlds in any supported language.

## World creation

| Source | What happens |
| --- | --- |
| AI | Generates a fresh shared setting and opening, then enters character preparation. No player characters are assigned automatically. |
| TXT / Markdown | Opens the system file picker. Review the imported text, provide a title and use it as a saved world. |
| Write your own | Enter the background in the creation screen. It is saved before creating the room. |
| Saved worlds | Search and inspect your saved worlds before starting another story. |

Worlds can also be generated and managed independently in **World library**. Background text is limited to 12 KB in UTF-8. Large novels and PDF/EPUB world imports are not supported yet.

World generation asks for 1,000–1,600 Chinese characters or about 700–1,000 words in word-separated languages, plus a separate actionable opening. Minimum length and repeated-background checks run before publication. Japanese and Korean have character-based targets. Output quality still depends on the selected model; failed generation is shown as an error rather than replaced by prewritten prose.

### Where the prompts live

| Purpose | Source |
| --- | --- |
| World structure, random dimensions and validation | [RandomStories.kt](domain/src/main/kotlin/story/domain/RandomStories.kt) |
| Localized world, character and continuation prompts | [prompts](domain/src/main/resources/prompts) |
| Character prompt and common request assembly | [Stories.kt](domain/src/main/kotlin/story/domain/Stories.kt) |
| Continuation requirements | [Localized prompts](domain/src/main/resources/prompts) — `NARRATE` |
| Fresh request IDs and recent-world avoidance | [WorldGeneration.kt](host/src/main/kotlin/story/runtime/WorldGeneration.kt) |
| Interface catalogs | [i18n](domain/src/main/resources/i18n) |

## Languages

Simplified Chinese, English, Traditional Chinese, Japanese, Korean, Spanish, Turkish, Russian, French and German are selectable. Interface and story language are independent. Generation prompts include instructions in the target language; JSON keys remain stable across languages. Changing interface language does not translate existing worlds or saves. Proper names, provider identifiers and imported text retain their original form.

Contributions from native speakers are welcome. See the [translation workflow](CONTRIBUTING.md#translations). There is no Vietnamese locale in this release.

## Models and data

The model list includes presets for cloud services, compatible gateways and local servers; availability and model IDs depend on the provider. Compatibility is verified before activation. Select a provider-supported Chat Completions or Responses API rather than assuming both are available.

Your device hosts the story engine and stores saves locally. Model requests can include world material, the character, permitted history, submitted actions and director facts. Cloud configurations send those inputs to the chosen provider. LAN guests review the room's inference scope before joining. Windows stores credentials through DPAPI; Android uses Keystore-backed storage. A model change applies to new stories; existing stories retain their original connection.

## Upgrading from earlier builds

Close DeepFantasy and retain your data directory when changing versions. Public version 0.0.1 has a lower Windows package version than the internal 0.1.x builds, so an existing 0.1.x installation may need to be uninstalled before installing 0.0.1. Keep your data directory when uninstalling. The language migration preserves existing worlds and records. Old stories pinned to the removed offline fixture remain readable, but no longer receive sample continuations. Connect a model and start a new story from the saved world.

## Build and verify

Use **JDK 21**. Android builds also require SDK Platform 35, Build Tools 35.0.0 and accepted SDK licenses. The project uses Gradle 8.13, Kotlin 2.2.20 and Compose Multiplatform 1.9.1. Windows MSI packaging requires WiX 3 on `PATH`.

```powershell
.\build.ps1                 # tests, Windows MSI, Android APKs and checksums
.\build.ps1 -DesktopOnly    # Windows only
.\verify-build.ps1 -LaunchDesktop
```

`build.ps1` uses prepared tools under `.tools` when present; otherwise configure `JAVA_HOME`, `ANDROID_HOME` and WiX. Initial dependency resolution needs network access. For development, run `gradlew.bat :desktopApp:run`; run host regression tests with `gradlew.bat :host:test`.

The Android debug APK is for testing. Release APKs are unsigned unless the publisher supplies `DEEPFANTASY_KEYSTORE`, `DEEPFANTASY_STORE_PASSWORD`, `DEEPFANTASY_KEY_ALIAS` and `DEEPFANTASY_KEY_PASSWORD`. Windows installers currently have no Authenticode signature.

## Architecture and current scope

| Module | Responsibility |
| --- | --- |
| `contracts` | JSON schemas, protocol and database definitions |
| `domain` | Worlds, characters, prompts and localization |
| `host` | Durable model jobs, SQLite state, turns, visibility and LAN hosting |
| `client` | Identity-scoped cache, preferences, exports and shared Compose UI |
| `desktopApp` / `androidApp` | Platform integration and packaging |

This is an actively developed application. LAN discovery, Android background hosting, cross-device host handover, late joining, AI-controlled players, general inventory/lifecycle simulation and full backup restoration still need work. Long-running multilingual model quality and mixed-device multiplayer require wider testing. See [development and acceptance notes](docs/en/DEVELOPMENT.en.md) for the detailed scope, or the [technical architecture](docs/en/ARCHITECTURE.en.md) for how each part is implemented.

Known issues affect review failure recovery, paused job retries, multiplayer dialogue visibility, timed submissions, endings and long contexts. The current build may lose an action or stall under those conditions. Review [known issues](docs/KNOWN_ISSUES.md) before extended play.
