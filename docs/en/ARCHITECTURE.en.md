# DeepFantasy Technical Architecture and Implementation

[Simplified Chinese](../zh-CN/ARCHITECTURE.zh-CN.md) · **English**

[Development and acceptance](DEVELOPMENT.en.md) · [Model prompt index](PROMPTS.en.md)

This document is derived from the 0.0.1 source and is written for developers who need to understand, maintain or extend the project. It focuses on how each part works, the trade-offs behind it, and how far the implementation currently goes. A data structure or operation in the protocol files does not mean the corresponding feature is finished; the gap between contract and implementation is covered in [3.4](#34-contract-versus-implementation) and [18](#18-current-boundaries).

## Contents

- [1. System overview](#1-system-overview)
- [2. Project structure and build](#2-project-structure-and-build)
- [3. Contract layer](#3-contract-layer)
- [4. Authoritative state storage](#4-authoritative-state-storage)
- [5. Command gateway: concurrency control and idempotency](#5-command-gateway-concurrency-control-and-idempotency)
- [6. Round engine](#6-round-engine)
- [7. Model job queue](#7-model-job-queue)
- [8. Staged resolution: dividing work between the model and the deterministic core](#8-staged-resolution-dividing-work-between-the-model-and-the-deterministic-core)
- [9. Memory, privacy and context budget](#9-memory-privacy-and-context-budget)
- [10. Model access layer](#10-model-access-layer)
- [11. World generation pipeline](#11-world-generation-pipeline)
- [12. LAN multiplayer: trust and transport](#12-lan-multiplayer-trust-and-transport)
- [13. Client: cache, offline and sync](#13-client-cache-offline-and-sync)
- [14. Cross-platform support and security boundaries](#14-cross-platform-support-and-security-boundaries)
- [15. Shared UI](#15-shared-ui)
- [16. Internationalization](#16-internationalization)
- [17. Testing and verification](#17-testing-and-verification)
- [18. Current boundaries](#18-current-boundaries)
- [19. Key constants](#19-key-constants)

## 1. System overview

### 1.1 Positioning

DeepFantasy is a local-first AI interactive fiction workspace for Windows x64 and Android 12+. A story corresponds to a room whose authoritative state is held by a host engine on one device. In solo play the client calls the host inside the same process. In multiplayer the other devices connect to the host over a local network, with a capacity of 1 to 4 players.

The core principle is **the model handles language, the host owns state**. The external model does three things only: it understands player input, points out which actions compete, and writes narration from each player's viewpoint. Whether an action is valid, who wins a contest, which facts hold, and when a result becomes visible to whom are all decided by host code and persisted, so disconnections, restarts and model failures each have a recovery path.

### 1.2 Scale

| Dimension | Count |
| --- | --- |
| Kotlin main sources | About 4,900 lines in 6 modules (long lines, dense) |
| Protocol contract | [contract_v1.json](../../contracts/src/main/resources/contracts/contract_v1.json), 11,226 lines: 320 definitions, 102 operations |
| Database scripts | Host: 57 tables, 43 triggers, 261 CHECK constraints. Client: 5 tables |
| Automated tests | 34 JUnit cases, 33 of which run by default |
| Languages | 10 interface languages and 10 story languages, chosen independently |

### 1.3 Technical capabilities

| Capability | Mechanism | Main code | Verified by |
| --- | --- | --- | --- |
| Contract-driven | One JSON Schema contract constrains the inputs and outputs of local calls and network frames, and declares the shapes of JSON database columns. A purpose-built validator runs at both ends of the gateway | [Protocol.kt](../../contracts/src/main/kotlin/story/contracts/Protocol.kt), [Gateway.kt](../../host/src/main/kotlin/story/runtime/Gateway.kt) | Every host test goes through `Engine.command` |
| Single-writer transactional core | One SQLite connection, `BEGIN IMMEDIATE`, WAL, `synchronous=FULL`, file lock, STRICT tables | [Database.kt](../../host/src/main/kotlin/story/runtime/Database.kt) | `stableDrawAcrossRestart` |
| Invariants enforced by the database | 261 CHECK constraints, 101 foreign keys, 43 triggers, 7 partial unique indexes | [host_v1.sql](../../contracts/src/main/resources/contracts/host_v1.sql) | Same test, plus an empty `foreign_key_check` |
| Optimistic concurrency and idempotency | Four kinds of token (revision, control revision, timing window, ticket) and three idempotent receipt stores | [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt), [Library.kt](../../client/src/main/kotlin/story/client/Library.kt) | `reservedDeadlineAndIdempotence` |
| Recoverable model jobs | Lease in a transaction, model I/O outside it, apply in a transaction. Classified errors, bounded retries, lease recovery at startup | [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) | `reopensAnExistingSoloTurnWithBlockedResolve` |
| The host owns randomness | The model can only request a draw through the `random_draw` tool. The value comes from the host's `SecureRandom` and is persisted | [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt), [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) | `stableDrawAcrossRestart` |
| Per-reader visibility | Publications and reading grants live in separate tables. History, snapshots, retrieval and prompts are all filtered by the reader's grants | [Memory.kt](../../host/src/main/kotlin/story/runtime/Memory.kt), [Engine.kt](../../host/src/main/kotlin/story/runtime/Engine.kt) | `panicDoesNotSeeWorldSecret`, `longHistoryRemainsScopedAndBounded` |
| Budgeted context assembly | A 24,000-byte budget, a stable prefix, item-by-item fitting and a recorded context manifest | [Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt) | `longHistoryRemainsScopedAndBounded` |
| Input intent classification | The existing review call separates action, speech, thought, silence and mixed input. Private input never competes | [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt), [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) | `worldCharactersKeepTheirOwnViewpointAndUnspokenReactionsStayPrivate` |
| Declarative script rules | A predicate DSL, one-shot branch marks, fixed-point evaluation, ending candidates | [Scripts.kt](../../host/src/main/kotlin/story/runtime/Scripts.kt) | `deterministicScriptBranches` |
| Atomic publication with two sequence numbers | `head_seq` and `visible_seq` are separate. Everything is published in one transaction once all narration is in | [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) | `privacyAndVote` |
| LAN trust bootstrapping | Self-signed certificate with SPKI pinning, hashed tokens, length-prefixed frames, a bounded thread pool | [LocalNetwork.kt](../../host/src/main/kotlin/story/connect/LocalNetwork.kt) | `loopbackTlsAndIdentity` |
| Dual-protocol model adapter | One parser for Chat Completions and Responses. Structured output, reasoning mode and output limits adjusted per provider | [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) | 5 cases in [DeepSeekTest.kt](../../host/src/test/kotlin/story/runtime/DeepSeekTest.kt) |
| World generation quality gates | Length checks, local near-duplicate detection, rotating inspiration, fresh seeds on retry | [WorldGeneration.kt](../../host/src/main/kotlin/story/runtime/WorldGeneration.kt), [RandomStories.kt](../../domain/src/main/kotlin/story/domain/RandomStories.kt) | 10 cases in [ReleaseWorldTest.kt](../../host/src/test/kotlin/story/runtime/ReleaseWorldTest.kt) |
| Ten languages in three layers | Interface strings, prompt catalogs and the story-language instruction are independent | [Languages.kt](../../domain/src/main/kotlin/story/domain/Languages.kt) | `allStoryLanguagesHaveCompleteModelInstructions` |
| Platform secret protection | Windows DPAPI. Android Keystore AES-GCM with the key name as associated data | [Main.kt](../../desktopApp/src/main/kotlin/story/desktop/Main.kt), [MainActivity.kt](../../androidApp/src/main/java/story/android/MainActivity.kt) | No automated case |
| Testability | Four injection points: clock, randomness, model and secret store. Tests use real SQLite | [Engine.kt](../../host/src/main/kotlin/story/runtime/Engine.kt) | All cases |

### 1.4 Overall structure

```mermaid
flowchart TB
    subgraph HOSTDEV["Hosting device (Windows or Android)"]
        direction TB
        UI["Shared Compose UI"]
        LIB["Client Library<br>cache · outbox · platform bridge"]
        CACHE[("Client SQLite")]
        LAN["LanHost<br>TLS server"]
        GW["Command gateway<br>contract checks · idempotent receipts"]
        ENG["Host Engine<br>rounds · visibility · resolution"]
        JOBS["Model job queue"]
        DB[("Host SQLite<br>single WAL writer")]
        SEC["Platform secret store"]
        UI --> LIB
        LIB -->|"in-process call"| GW
        LIB --> CACHE
        LAN --> GW
        GW --> ENG
        ENG --> DB
        JOBS --> DB
        ENG --> JOBS
        ENG --> SEC
        LAN --> SEC
    end
    PEER["Other device<br>same UI and Library"] -->|"invitation · TLS · length-prefixed JSON frames"| LAN
    JOBS -->|"HTTPS or loopback HTTP"| MODEL["Model service<br>Chat Completions or Responses"]
```

Local and network calls enter the same command gateway, which is why solo and multiplayer play share one set of rules. The arrow from "other device" to `LanHost` represents entering the host through the network layer. The connections themselves are carried by `LanHost` and `Peer` in [LocalNetwork.kt](../../host/src/main/kotlin/story/connect/LocalNetwork.kt).

## 2. Project structure and build

### 2.1 Modules and dependency direction

```mermaid
flowchart LR
    DESK["desktopApp"] --> CLIENT["client"]
    AND["androidApp"] --> CLIENT
    CLIENT --> HOST["host"]
    HOST --> DOMAIN["domain"]
    DOMAIN --> CONTRACTS["contracts"]
    DESK -. "compiles the shared UI sources" .-> SHARED["client/src/sharedUi"]
    AND -. "compiles the shared UI sources" .-> SHARED
    DESK -. "supplies the SQLite driver" .-> HOST
    AND -. "supplies the SQLite driver" .-> HOST
```

| Module | Responsibility | Main contents | Size |
| --- | --- | --- | --- |
| `contracts` | Protocol operations, JSON Schema validator, database scripts | [Protocol.kt](../../contracts/src/main/kotlin/story/contracts/Protocol.kt), [contract_v1.json](../../contracts/src/main/resources/contracts/contract_v1.json), [host_v1.sql](../../contracts/src/main/resources/contracts/host_v1.sql), [host_v2.sql](../../contracts/src/main/resources/contracts/host_v2.sql), [client_v1.sql](../../contracts/src/main/resources/contracts/client_v1.sql) | 80 lines of Kotlin, 11,226 lines of JSON, 981 lines of SQL |
| `domain` | World and character structures, prompt assembly, inspiration catalogs, language instructions | [Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt), [RandomStories.kt](../../domain/src/main/kotlin/story/domain/RandomStories.kt), [CharacterCreation.kt](../../domain/src/main/kotlin/story/domain/CharacterCreation.kt), [WorldPreferences.kt](../../domain/src/main/kotlin/story/domain/WorldPreferences.kt), [Languages.kt](../../domain/src/main/kotlin/story/domain/Languages.kt) | About 244 lines |
| `host` | Authoritative state, command dispatch, rounds, job queue, memory, script rules, model adapter, LAN transport | [runtime/](../../host/src/main/kotlin/story/runtime/), [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt), [LocalNetwork.kt](../../host/src/main/kotlin/story/connect/LocalNetwork.kt) | About 1,320 lines |
| `client` | In-process and remote call entry, cache, outbox, export, platform bridge | [Library.kt](../../client/src/main/kotlin/story/client/Library.kt), [Storage.kt](../../client/src/main/kotlin/story/client/Storage.kt), [ModelProviders.kt](../../client/src/main/kotlin/story/client/ModelProviders.kt), [WorkspacePreferences.kt](../../client/src/main/kotlin/story/client/WorkspacePreferences.kt) | About 453 lines |
| `client` shared UI | Compose interface shared by desktop and Android | 11 files under [ui/](../../client/src/sharedUi/kotlin/story/ui/) | About 2,450 lines |
| `desktopApp` | Windows entry, DPAPI, file dialogs, PDF, installer | [Main.kt](../../desktopApp/src/main/kotlin/story/desktop/Main.kt) | About 215 lines |
| `androidApp` | Android entry, Keystore, document picker, PDF | [MainActivity.kt](../../androidApp/src/main/java/story/android/MainActivity.kt) | About 115 lines |

### 2.2 Build design

- **A pure-JVM engine.** `contracts`, `domain`, `host` and `client` are ordinary JVM libraries. `host` declares the SQLite driver as `compileOnly` only. The two platform apps supply the JVM and the Android builds of AndroidX Bundled SQLite 2.5.2 respectively. The same engine code and SQL run on both platforms, which lets host tests use real SQLite directly on the JVM.
- **How the UI is shared.** The UI sources live in `client/src/sharedUi/kotlin` and are compiled by `desktopApp` and `androidApp` as an extra source directory. No multiplatform plugin is involved. Desktop uses Compose Multiplatform 1.9.1. Android uses Compose Material 1.9.3.
- **Toolchain.** Kotlin 2.2.20, Gradle 8.13 and AGP 8.9.2. Code is compiled with the JDK 21 toolchain and targets JVM 11 bytecode.
- **Reproducible dependencies.** `lockAllConfigurations()` with a `gradle.lockfile` per module. Repositories are declared only in [settings.gradle.kts](../../settings.gradle.kts), which also enables `FAIL_ON_PROJECT_REPOS`. The Gradle distribution is verified by SHA-256.
- **Android.** The module is included on demand with `-Pandroid=true`. `minSdk` is 31 and `targetSdk` is 35. The manifest requests only `INTERNET` and disables `allowBackup`.
- **Windows.** Compose `packageMsi` (WiX) with a jlink-trimmed runtime (`java.naming`, `jdk.crypto.ec`, `java.management`, `jdk.unsupported`). A fixed `upgradeUuid` supports in-place upgrades.
- **Delivery scripts.** [build.ps1](../../build.ps1) runs the tests, builds the desktop distribution and MSI, builds the Android packages, copies the artifacts to `dist` while comparing hashes, and writes `SHA256SUMS.txt`. [verify-build.ps1](../../verify-build.ps1) checks the manifest, the APK signature and 16 KB alignment. With `-LaunchDesktop` it starts the packaged executable, renders 11 screens and checks that each capture is not blank.

## 3. Contract layer

### 3.1 One contract, four uses

[contract_v1.json](../../contracts/src/main/resources/contracts/contract_v1.json) is the single source of truth for the whole project. It uses the JSON Schema 2020-12 dialect.

| Block | Size | Contents |
| --- | --- | --- |
| `$defs` | 320 definitions | Data types, plus a separate input and output structure for every operation |
| `x-operations` | 102 operations | Module number, scope, input reference and output reference for each operation |
| `x-model-outputs` | 19 purposes | Declared shapes of model replies |
| `x-storage-json` | 52 columns | Declared shapes of the JSON text columns in the database. At runtime, CHECK constraints only guarantee valid JSON |

Operations fall into four scopes, and only the first two may appear in a network frame. The root definition `WireRequest` is a `oneOf` that enumerates exactly those 69 operations. Internal and local operations are not among them, and the gateway checks the scope again at runtime.

| Scope | Count | Meaning |
| --- | --- | --- |
| `W` | 51 | Write commands. Require authentication and are covered by idempotent receipts |
| `R` | 18 | Read commands |
| `I` | 20 | Host-internal operations |
| `L` | 13 | Device-local operations, such as model configuration and storage migration |

The `module` number of each operation corresponds to a section comment in the SQL scripts (`-- 01` to `-- 14`), which makes it easy to move between the contract and the table definitions.

### 3.2 The validator

`Contract.matches` in [Protocol.kt](../../contracts/src/main/kotlin/story/contracts/Protocol.kt) is a recursive validator of about 40 lines. No JSON Schema library is involved. The keywords it implements are exactly the ones the contract uses:

| Category | Keywords |
| --- | --- |
| Composition | `$ref`, `oneOf`, `anyOf`, `allOf`, `not`, `if` / `then` / `else` |
| Type and value | `type`, `const`, `enum` |
| Strings | `minLength`, `maxLength` (counted in code points, so Chinese is treated fairly), `pattern` |
| Numbers | `minimum`, `maximum` |
| Arrays | `items`, `minItems`, `maxItems`, `uniqueItems` |
| Objects | `properties`, `required`, `additionalProperties`, `minProperties` |

Validation happens at four places, and local and network calls take the same path:

1. `Engine.command`: look up the operation, check the scope, validate the input, execute, validate the output.
2. `LanHost.serve`: validate the input before handling and the output before replying.
3. `Peer.call`: the client validates the reply against the output structure once more.
4. `domain`: world specs and character cards are validated as `WorldSpec` and `CharacterCard` before publication and binding.

### 3.3 Canonical form and hashes

`canonical()` sorts the keys of a JSON object and emits it compactly. `hash()` computes SHA-256. Together they give any structure a stable digest, which serves four purposes in the project:

| Use | Location |
| --- | --- |
| World version digest, `world_version.digest` | `publishWorld` |
| `lock_hash` of the frozen action list, referenced by the plan table as a foreign key | `maybeLock` |
| Idempotent request digest, `command_receipt.request_hash` | `Engine.command`, `Library.send` |
| Model job input digest, `input_hash` | `enqueue` |

### 3.4 Contract versus implementation

The contract is a superset. 29 of the 102 operations are handled through the command gateway, which is 42% of the 69 network-reachable operations.

| Scope | Wired | Operations |
| --- | --- | --- |
| `W` | 19 of 51 | `room.create`, `room.start`, `room.randomCreate`, `room.randomRetry`, `character.prepare`, `character.confirm`, `action.begin`, `action.submit`, `action.wait`, `action.hesitate`, `action.saveDraft`, `round.closeSubmissions`, `ending.propose`, `ending.vote`, `job.retry`, `world.manage`, `link.hello`, `auth.join`, `auth.resume` |
| `R` | 10 of 18 | `room.sync`, `room.list`, `room.randomStatus`, `lobby.read`, `character.readDraft`, `action.status`, `action.readDraft`, `story.page`, `world.library`, `invite.preview` |

The remaining operations fall into three groups:

- `I`-scope operations do not pass through the command gateway, and a runtime call is rejected. 14 of them have an equivalent internal function that is simply not routed by operation name:

| Contract operation | Equivalent implementation |
| --- | --- |
| `round.lock` | `maybeLock` |
| `resolve.plan`, `resolve.commit` | The `PLAN` and `RESOLVE` jobs with `commitTurn` |
| `random.draw` | `draw` |
| `ending.seal` | `seal` |
| `room.presence` | `touch`, called in passing by `lobby.read` and `room.sync` |
| `round.expire` | `clock` |
| `script.evaluate` | `evaluateScript` |
| `story.publish` | `publication`, `finishPublication` |
| `knowledge.grant` | The `knowledge` row written by `commitTurn` |
| `agent.enqueue`, `agent.claim`, `agent.finish` | `enqueue`, plus the lease and apply phases of `work` |
| `view.context` | `recall`, `compilePrompt` and `context_manifest` |

- `L`-scope operations are covered by in-process `Library` functions. For example, `configure` stands in for `model.configure`, `send` for `client.send` and `snapshot` for `client.apply`.
- `x-model-outputs` declares 19 model purposes with fairly rich reply shapes. The runtime enqueues 7 purposes and uses narrower replies: `REVIEW` returns `pass` and `mode`, `PLAN` returns `contestants`, `RESOLVE` returns `draw`, and narration returns `text`. The fuller shapes in the contract are reserved for later capabilities. The current code does not produce them.

## 4. Authoritative state storage

### 4.1 Concurrency model

[Database.kt](../../host/src/main/kotlin/story/runtime/Database.kt) configures SQLite as a single-writer core inside the process:

| Means | Effect |
| --- | --- |
| One connection, every method `@Synchronized` | Reads and writes are fully serialized within a process. No two statements interleave |
| `BEGIN IMMEDIATE` | A transaction takes the write lock at the start, so it never fails halfway through on a lock upgrade |
| `journal_mode=WAL` | Writes go to a write-ahead log first, so a crash recovers to a consistent state |
| `synchronous=FULL` | Every commit is synced to disk |
| `foreign_keys=ON` with `STRICT` tables | The database enforces foreign keys and strict column types |
| `tryLock` on a `.lock` file | The same database file cannot be opened by two instances |

Every query uses bound parameters. User input never becomes SQL text. Columns are read back as strings and converted by helpers such as `Row.n()`. Type correctness is enforced by the STRICT tables at write time.

### 4.2 Invariants carried by the database

The rules are not only written in Kotlin. [host_v1.sql](../../contracts/src/main/resources/contracts/host_v1.sql) uses 261 CHECK constraints, 101 foreign keys, 43 triggers and 7 partial unique indexes to push the key invariants down into the database. If a code path forgets a check, the write is still rejected.

| Invariant | How it is expressed |
| --- | --- |
| Published worlds, scripts, plans and events can never be modified or deleted | 10 `immutable_*` triggers |
| A room's mode, style, language, world, script and capacity are fixed at creation | Trigger `room_fixed` |
| Capacity is 1 to 4. Solo capacity is 1. Multiplayer starts from 2 players. Script style matches `script_id`. `visible_seq` never exceeds `head_seq` | CHECK constraints on `room` |
| A room has at most one open round | Partial unique index `one_open_round` |
| A subject and predicate pair has at most one current fact | Partial unique index `one_current_fact` |
| A random result cannot change once produced | Trigger `sealed_roll`, plus the CHECK `value < upper_bound` |
| A room has one ending, at most one open vote at a time, and a vote needs every eligible player | `UNIQUE(room_id)` on `ending`, `ending_one_open`, triggers `guard_ending_insert` and `ending_frozen` |
| Final death is irreversible. A retired seat stays retired | Triggers `final_death_is_terminal`, `retired_permanent` |
| Cross-table references must belong to the same room | 22 `guard_*` triggers covering seats, members, actors, action points, knowledge and more |
| JSON columns must be valid JSON | 48 `json_valid()` CHECK constraints |
| Hash columns must be 64 lowercase hex characters | `length(x)=64 AND x NOT GLOB '*[^0-9a-f]*'` |

The 57 tables by area. The runtime currently reads and writes 33 of them:

| Area | Tables |
| --- | --- |
| Identity and admission | `principal`, `device_auth`, `invite`, `recovery_ticket`, `host_node` |
| Worlds and source material | `source_asset`, `fragment`, `stored_blob`, `world_version`, `world_shelf`, `world_draft`, `world_code`, `asset_grant` |
| Scripts | `script_version`, `script_rule`, `script_mark` |
| Rooms and seats | `room`, `member`, `seat`, `manager_offer`, `random_launch` |
| Characters | `role_draft`, `entry_decision`, `actor`, `control_log` |
| Rounds and actions | `game_round`, `action_point`, `submission`, `action_input`, `private_draft` |
| Models | `model_profile`, `model_job`, `model_usage_call`, `memory_digest` |
| Resolution and facts | `resolution_plan`, `random_check`, `story_event`, `item`, `fact`, `milestone` |
| Endings | `ending_request`, `ending` |
| Knowledge and publication | `knowledge`, `publication`, `reader_grant`, `delivery`, `published_view`, `reading_mark`, `team_presence` |
| Collaboration | `chat`, `offer` |
| Operations | `export_job`, `command_receipt`, `checkpoint`, `issue`, `metric`, `task_outbox` |

Five more tables are created with `CREATE TABLE IF NOT EXISTS` when the engine starts: `active_profile` (the model profile bound to a room), `window_ticket` (timing-window tickets), `model_attempt_result` (model results parked while a room is paused), `context_manifest` (context manifests) and the full-text search virtual table `story_search`.

### 4.3 Core data model

```mermaid
erDiagram
    WORLD_VERSION ||--o{ ROOM : "referenced by"
    ROOM ||--o{ SEAT : "seats"
    ROOM ||--o{ MEMBER : "members"
    SEAT |o--o| ACTOR : "bound to"
    ROOM ||--o{ GAME_ROUND : "rounds"
    GAME_ROUND ||--o{ ACTION_POINT : "action windows"
    ACTION_POINT ||--o{ ACTION_INPUT : "input versions"
    ACTION_POINT ||--o{ SUBMISSION : "reservations"
    GAME_ROUND ||--o| RESOLUTION_PLAN : "locked plan"
    RESOLUTION_PLAN ||--o{ RANDOM_CHECK : "draws"
    GAME_ROUND ||--o{ STORY_EVENT : "events"
    STORY_EVENT ||--o{ FACT : "produces"
    FACT ||--o{ KNOWLEDGE : "known by"
    ROOM ||--o{ PUBLICATION : "publications"
    PUBLICATION ||--o{ READER_GRANT : "grants"
    ROOM ||--o{ MODEL_JOB : "model jobs"
```

The result of a round is stored in four layers, each answering a different question:

| Layer | Table | Question answered |
| --- | --- | --- |
| Events | `story_event` | What happened. Append-only, immutable, unique per sequence number within a room, and able to reference the draw that produced it |
| Facts | `fact` | Which statements hold over which span. `start_seq` and `end_seq` form a sequence interval, and a subject and predicate pair has one current value |
| Knowledge | `knowledge` | At which sequence a character learned a fact |
| Publications | `publication` with `reader_grant` | Which text a given reader may read |

A `publication` is unique within a room by `source_key` (round, reader, kind), which makes it naturally idempotent. `reader_grant.prev_id` threads a timeline for each reader, and the client walks backwards along it when reading offline.

### 4.4 Migration and startup recovery

Migration scripts live in the contract resources and run step by step according to `user_version`:

| Version | Content |
| --- | --- |
| 0 to 1 | Run `host_v1.sql` or `client_v1.sql` |
| 1 to 2 (host only) | `host_v2.sql` replaces the trigger `random_launch_room_guard` and relaxes the limit that random setup places on the room's setup mode |
| 2 to 3 (host), 1 to 2 (client) | Language expansion. Rebuilds `world_version`, `room` and `client_preference` and widens the language CHECK from two values to ten |

The language expansion follows the procedure recommended in the SQLite documentation: turn foreign keys off, create the new table, copy the data, drop the old table, rename, then recreate the dependent indexes and triggers, and finally run `foreign_key_check`. A failure at any step rolls everything back. [oldDatabaseUpgradesWithoutLosingWorldsAndAcceptsNewLanguages](../../host/src/test/kotlin/story/runtime/ReleaseWorldTest.kt) exercises this upgrade path with a version 1 database that already contains a saved world.

The script executor splits statements by line: a line ending in a semicolon ends a statement. Trigger bodies are therefore written on a single line, which is worth knowing when reading the SQL.

Every time the engine opens, it also performs a recovery pass:

| Fix at startup | Reason |
| --- | --- |
| Leftover `LEASED` rows in `model_job` become `RETRY` | The previous run exited during a model call |
| Leftover `PENDING` rows in `model_usage_call` are marked `UNKNOWN` | The call may have been billed, but its result was lost |
| Running and sealed rooms are marked `pause='RESTART'` | Timers wait until a player visits again |
| Open ending votes are set to `CANCELLED` | The online set the vote depended on is no longer valid |

## 5. Command gateway: concurrency control and idempotency

### 5.1 Command pipeline

```mermaid
flowchart LR
    IN["Call: in-process or network frame"] --> OP["Look up the operation and scope"]
    OP --> VI["Validate the input structure"]
    VI --> TX["BEGIN IMMEDIATE"]
    TX --> RC{"Receipt exists?"}
    RC -->|"same request digest"| HIT["Return the stored result"]
    RC -->|"different request digest"| STALE["Reject with STALE"]
    RC -->|"no receipt"| DISP["dispatch handles it"]
    DISP --> VO["Validate the output structure"]
    VO --> WR["Write the receipt and commit"]
```

A write command and its receipt commit in the same transaction, so "executed but not recorded" and "recorded but not executed" cannot happen. Local and network calls share this pipeline. The only difference is where the identity comes from: a local call uses the local principal, and a network call uses the principal obtained through `auth.resume`.

### 5.2 Optimistic concurrency tokens

The host does not lock actions. Instead each request carries back the version it was based on. A mismatch on any item returns `STALE` or `LATE`. The client refreshes its snapshot and retries, and the draft is not lost.

| Token | Where it lives | What it prevents |
| --- | --- | --- |
| `revision` | Action point, character draft, room | Writes based on a stale version |
| `controlRev` | Action point and input | Old requests issued before control changed |
| `window` | Action point, stored as `timer_epoch` | Replay across rounds |
| `ticket` | One random ticket per action point per round | Submissions from a client that never synced the current state |
| `sentMs` | Client-reported elapsed time | Cross-checks the client clock against the host clock |
| `visibleSeq` | Ending proposal | Proposing an ending from a stale state |

### 5.3 Three idempotency stores

| Location | Mechanism |
| --- | --- |
| Host commands | `command_receipt` is unique per (principal, request ID) and stores the request digest with the full result. The same ID with the same content returns the stored result. The same ID with different content is rejected |
| Joining a room | The result of `auth.join` is parked in the host secret store under a digest of (token, request ID, body). A network retry returns the same credential and does not consume another seat |
| Client outbox | `client_outbox` deduplicates by request digest. Pending commands with identical content reuse one request ID, so when they are resent after a network failure the host returns the receipt |

### 5.4 Error codes

Every business rejection throws a `Rejected` carrying an error code. The network layer places the code in the reply unchanged.

| Code | Meaning |
| --- | --- |
| `AUTH_REQUIRED` | A network call without a valid credential |
| `ACCESS_DENIED` | Not a member of the room, not the host, or the scope is not allowed |
| `STALE` | A version, revision or request digest does not match |
| `LATE` | Outside the action window |
| `ROUND_LOCKED` | The round is not collecting, or submissions are closed |
| `ROOM_FULL` | No free seat, or play has started |
| `CHARACTER_TAKEN` | Another player already plays this name |
| `UNSUPPORTED` | Defined in the contract, but has no handler |
| `INVALID_INPUT` | Structural validation failed |
| `MODEL_*`, `WORLD_*`, `CONTEXT_LIMIT` | Related to models and world generation. See sections 10 and 11 |

## 6. Round engine

### 6.1 State machine

```mermaid
stateDiagram-v2
    [*] --> LOBBY
    LOBBY --> COLLECTING: room.start
    COLLECTING --> LOCKED: every acting character is ready
    LOCKED --> RESOLVING: plan written to resolution_plan
    RESOLVING --> RENDERING: facts committed, head_seq advances
    RENDERING --> COLLECTING: narration published, visible_seq catches up
    COLLECTING --> EPILOGUE: all players agree to end
    EPILOGUE --> DONE: epilogues published
    DONE --> [*]
```

The phase is recorded in `room.phase`. Its relationship with `game_round.state` is:

| `room.phase` | `game_round.state` | Meaning |
| --- | --- | --- |
| `LOBBY` | No round | Waiting for players to join and confirm characters |
| `COLLECTING` | `COLLECTING` | Collecting actions |
| `LOCKED` | `LOCKED` | The action list is frozen, waiting for the contest to be identified |
| `RESOLVING` | `RESOLVING` | The plan is stored, waiting for resolution and the draw |
| `RENDERING` | `COMMITTED` | Facts are committed, narration is being written for each player |
| `COLLECTING` | Previous round `PUBLISHED`, new round `COLLECTING` | Narration is published together and the next round opens |
| `EPILOGUE` | The open round is set directly to `PUBLISHED` | Writing epilogues |
| `DONE` | — | The story is complete |

The schema also reserves `OPENING`, `AUTO` and `NO_ACTION` for automatic advancement and no-action phases. The current code does not write these values.

### 6.2 Timing model

In a timed round each action point keeps its own time ledger instead of a single deadline timestamp:

| Field | Purpose |
| --- | --- |
| `remaining_ms` | Time remaining when last persisted |
| `checkpoint_ms` | When it was persisted. While running, the time remaining equals `remaining_ms` minus the time elapsed since the checkpoint |
| `grace_left_ms` | Grace period remaining, 2,000 ms by default |
| `clock_state` | `RUNNING`, `FROZEN`, `UNLIMITED` or `CLOSED` |
| `timer_epoch` | Timing window number, incremented each round |

This design gives three properties:

- **Model latency is not charged to the player.** After submission the action point enters `CHECKING`. The clock freezes and records the remaining time. If the review asks for a rewrite, the clock continues from where it froze.
- **Pausing is lossless.** A paused room keeps the remaining time. On resume the checkpoint is reset to now, and the player sees the balance from before the pause.
- **Accurate after a restart.** The clock thread writes the remaining time back to the database every second. After a process restart the last persisted value is used.

### 6.3 Two-phase submission

The client sends two commands when submitting an action:

1. `action.begin`: registers a reservation before the deadline. It carries the revision, window, ticket, body hash and ticket hash, but not the body.
2. `action.submit`: carries the body.

Within the grace period the host still accepts a submission that meets all of these conditions: a reservation exists in state `RESERVED`, the body hash and the ticket hash both match, and the current time is earlier than whichever comes first of "remaining time plus grace" and "submission close plus grace". Even if the body is delayed on the wire, the action survives as long as the reservation arrived before the deadline.

The host may close submissions early (`round.closeSubmissions`). Players without a reservation turn hesitant immediately. Players with a reservation can still complete their submission within the grace period.

### 6.4 Presence detection and pausing

Presence is held in host memory. Every `room.sync` or `lobby.read` updates the timestamp of that principal, and a sync within the last 20 seconds counts as online. A clock thread triggered by `Library` once per second checks every running room:

| Situation | Handling |
| --- | --- |
| No player is online | The room pauses with reason `EMPTY` |
| The online set differs from the eligible set of an open vote | The vote is cancelled |
| An action times out, or the grace period after closing has passed | Reservations are voided and actions that are not ready turn hesitant |
| More than 1 second since the last checkpoint and the clock is running | Write back the remaining and grace time |
| No pending reservation with a higher revision, and everyone is ready | Freeze the action list |

Any new action input, the freezing of the action list and any room pause cancel an open ending vote.

## 7. Model job queue

### 7.1 The job record

Every model call first becomes a row in `model_job`. A worker thread then executes it.

| Column group | Columns | Purpose |
| --- | --- | --- |
| Identity | `id`, `logical_key`, `purpose`, `subject`, `boundary`, `epoch`, `attempt` | `logical_key` is built from room, purpose, subject and boundary and is unique, so the same logical task can only be enqueued once |
| Ownership | `requester_id`, `room_id` | Decide which model profile and story language are used |
| Model binding | `profile_id` | Fixed at enqueue time. A retry does not switch models |
| Reproduction | `prompt_ver`, `prompt_locale`, `output_language`, `schema_ver`, `prefix_hash`, `input_hash` | Prompt version and input digest |
| Payload | `input_json`, `output_json` | The complete input snapshot and the model reply |
| Scheduling | `state`, `lease_until`, `retry_ms`, `error` | Lease, back-off time and the classified error |

### 7.2 Three-phase execution

```mermaid
stateDiagram-v2
    [*] --> QUEUED: enqueue
    QUEUED --> LEASED: leased in a transaction
    RETRY --> LEASED: retry_ms reached
    LEASED --> DONE: model returned, result applied in a transaction
    LEASED --> RETRY: failed with fewer than 3 attempts, room paused, or left over from a restart
    LEASED --> BLOCKED: third attempt failed
    BLOCKED --> QUEUED: host retries
    DONE --> [*]
```

`Engine.work()` is driven by a single-thread scheduler every 100 ms and handles at most one job per run, in three phases:

1. **Lease in a transaction.** Pick a due job whose room is not paused, set its state to `LEASED` and increment the attempt count.
2. **Call the model outside any transaction.** This step holds no database transaction, so slow remote inference never blocks command handling.
3. **Apply in a transaction.** Confirm the job is still `LEASED`, then write the result and advance the business state. If the room was paused in the meantime, the result is parked in `model_attempt_result` and the job returns to `RETRY`. The next run uses the parked result and does not call the model again.

The single thread means model calls within a host process are serial. The concurrency ceiling is decided in this one place.

### 7.3 Error classification and recovery

| Situation | Error code |
| --- | --- |
| HTTP 401 or 403 | `MODEL_AUTH` |
| HTTP 402 | `MODEL_BILLING` |
| HTTP 404 | `MODEL_NOT_FOUND` |
| HTTP 429 | `MODEL_LIMIT` |
| Other 4xx | `MODEL_REQUEST` |
| Other non-success status, or a body over 1 MiB | `MODEL_UNAVAILABLE` |
| Network exception | `MODEL_CONNECTION` |
| Output hit its length limit | `MODEL_TRUNCATED` |
| Response filtered or incomplete | `MODEL_INCOMPLETE` |
| No text returned | `MODEL_RESPONSE_EMPTY` |
| Reply is not valid JSON, or has the wrong shape | `MODEL_RESPONSE` |
| Any other exception | `TURN_ERROR` |

Retry rules:

- At most 3 automatic attempts. The back-off is 0.5 seconds times the number of attempts so far.
- If the third attempt fails, the job is marked `BLOCKED`. The action behind a review job then turns hesitant, and a character draft is marked invalid.
- The host can manually retry blocked jobs other than reviews (`job.retry`). Submitted actions are not lost.
- OkHttp has connection-failure retries and redirects disabled, so hidden retries cannot cause unexpected billing. Retries are entirely owned by the job queue and remain auditable.

A model call may be resent after a host crash, so exactly-once external inference is not guaranteed.

### 7.4 The seven tasks

| Task | Trigger | Input highlights | Output | Next |
| --- | --- | --- | --- | --- |
| `RANDOM_SETUP` | Generate a world | Preferences, inspiration, request ID | `title`, `setting`, `opening` | Validate, check for duplicates, publish the world |
| `CHARACTER_GENERATE` | AI drafts a character | World title, opening, seat, names to avoid | `name`, `background`, `traits` | Written back to the character draft |
| `REVIEW` | Submit an action | Action text, character card, the player's granted history | `pass`, `mode` | Ready if passed, otherwise ask for a rewrite |
| `PLAN` | Everyone is ready | The frozen action list | `contestants` | Written to `resolution_plan` |
| `RESOLVE` | Plan complete | Actions, contestants, stage | `draw` | The host draws |
| `NARRATE` | Facts committed | Each player's own intent, mode and outcome | `text` | Published together once all are done |
| `EPILOGUE` | Story sealed | Character, fixed ending text if any | `text` | Publish the epilogue |

A solo room has no rivals. `PLAN` and `RESOLVE` produce empty results locally without calling the model. A solo round needs only one review and one narration.

## 8. Staged resolution: dividing work between the model and the deterministic core

An action passes through six stages from submission to publication. Each stage is either fully deterministic or confines the model's free-form output to a small structure that can be validated.

### 8.1 Review: whether it passes, and what kind of input it is

The `REVIEW` call answers two questions only: is this a clear attempt, and what kind of input is it?

| `mode` | Example | Handling |
| --- | --- | --- |
| `ACTION` | I unfold the letter | Competes, and can trigger a literal-code attempt |
| `SPEECH` | I say: "I don't know how to begin." | Competes |
| `MIXED` | Not knowing how to begin, I hand her the letter | Competes |
| `THOUGHT` | I suspect she received the letter long ago | Does not compete. The original text goes only into this player's own narration |
| `SILENCE` | I don't know how to begin | Does not compete. Carried by a pause |
| `AUTO` | Cannot tell | Keeps the text, and narration reads it in context |

In the frozen action list, thoughts and silence have an empty `text`, so they can neither compete for a resource nor trigger a password-style attempt. The classification reuses the existing review call and adds no model request.

### 8.2 Locking and planning

Once everyone is ready, the host freezes the action list into `lock_list` and computes and stores `lock_hash`. The following `PLAN` asks the model to name the characters contending for the same indivisible opportunity. A contestant that is not in the round's action list makes the reply invalid. Contestants with empty action text are dropped.

### 8.3 The host draws

The model cannot produce its own random number. In a multiplayer contest the `RESOLVE` request carries one tool, `random_draw`, and the model can only call it to request a draw:

| Stage | What the model may do | What the host does |
| --- | --- | --- |
| `first` | Must request a draw (`tool_choice` is `required`) | Draws one contestant and writes `random_check` |
| `agreement` | May request another draw, or finish | Draws between "agreed" and "refused". A refusal means nobody gets the opportunity |
| `final` | Returns `{"draw":"none"}` | Commits the facts |

The draw uses `SecureRandom`. The options, upper bound, value and outcome are all persisted and sealed by a trigger. Re-running the same plan and stage reads the stored result, so neither a process restart nor a network retry changes fate. If the model returns another tool call or extra arguments, the reply is treated as invalid.

### 8.4 Fact commit

`commitTurn` writes the event and fact for every action in one transaction:

- One `FactSet` event and one fact per action. The predicates are currently only `lockAttempt`, `berth` and `turn`, with the values `OPENED`, `MISSED`, `GRANTED`, `WAIT` and `ACTED`.
- Facts carry a sequence interval. The old row's `end_seq` is closed and the new row starts at the current sequence.
- The acting character receives the matching knowledge row.

The fact vocabulary is small by design. It is a starting point, not a general world-state reduction.

### 8.5 Declarative script rules

A room may be bound to a script made of prioritized rules. A rule's condition is a small predicate DSL:

| Operation | Meaning |
| --- | --- |
| `all`, `any`, `not` | Logical composition, nesting depth at most 24 |
| `eq`, `gte` | Compare the current fact of a subject and field |
| `factExists`, `eventExists`, `flag` | Existence checks |

`evaluateScript` runs after every fact commit:

- A `BRANCH` rule fires at most once per room and may set a flag when it does. Evaluation loops until no further rule fires, so one branch can enable another.
- When an `ENDING` rule matches, an ending candidate is recorded. The interface reports that a conclusion is available. Players may keep acting, or the host may open an ending vote. On sealing, the rule's fixed ending text is handed to the epilogue jobs.

The rule engine works in this release, but there is no way to author or publish scripts. The only existing scripts come from the two legacy preset dock worlds.

### 8.6 Per-viewpoint narration and atomic publication

After the facts are committed and `head_seq` has advanced, the host enqueues one `NARRATE` job per player. Each job's input contains only that player's character, intent, mode, outcome and granted history.

When every narration job is done, `finishPublication` writes all publications in one transaction, moves `visible_seq` up to `head_seq`, produces a digest for each reader and opens the next round. Keeping `head_seq` and `visible_seq` apart guarantees that some players never read new passages while others are still in the old round.

```mermaid
sequenceDiagram
    participant P as Player client
    participant G as Command gateway and SQLite
    participant W as Job worker
    participant M as Model service
    P->>G: action.begin reservation (timed rounds)
    P->>G: action.submit (revision, window, ticket)
    G->>G: Check tokens, enqueue REVIEW, freeze the clock
    W->>M: REVIEW (the player's granted context)
    M-->>W: pass and mode
    W->>G: Ready, or ask for a rewrite
    G-->>P: Status polling
    Note over G: Everyone ready. Freeze the action list and store its hash
    W->>M: PLAN (identify contestants)
    M-->>W: contestants
    W->>M: RESOLVE (random_draw tool)
    M-->>W: Request a draw
    W->>G: Host draws and persists, commits facts, head_seq advances
    W->>M: One NARRATE per player
    M-->>W: Narration for each viewpoint
    W->>G: Publish together once all are done, visible_seq catches up, next round opens
    P->>G: room.sync for a snapshot, story.page to page history
```

### 8.7 Ending vote

The host opens a vote on the visible sequence number. The story is sealed once every online and eligible player agrees.

| Constraint | Guarantee |
| --- | --- |
| Only the host may propose, and must supply the current `visibleSeq` | The proposal refers to the state the players have already read |
| The eligible set is fixed to online players at proposal time, and every later vote must find it equal to the current online set | The vote lapses when someone leaves or joins |
| Any disagreement rejects immediately. Any new action also cancels the vote | A vote represents the wish of everyone right now |
| In a solo room a proposal passes at once | There is nobody to negotiate with |
| After sealing, each player receives an epilogue based on the facts they know | Viewpoint isolation holds to the end |

## 9. Memory, privacy and context budget

### 9.1 Who sees what

| Reader | Visible range |
| --- | --- |
| Player | Publications granted to them. History paging, snapshots, memory retrieval and model prompts are all filtered through `reader_grant` |
| Host device | The database holds all authoritative data, including every player's private publications |
| Model service | Review and narration receive only the current reader's granted history. When a multiplayer room identifies a contest, it receives every player's action text for the round, except thoughts and silence |

Before joining, a player can see which model the room uses and its inference scope (five categories: actions, characters, story history, world material and director facts). Joining requires explicit consent to that scope.

### 9.2 Memory recall

`recall` assembles the history for one model call. All four sources are filtered by grants and by the boundary:

| Source | Count | Notes |
| --- | --- | --- |
| Opening | At most 2 | The starting point of the story. Always part of recall |
| Recent text | 5 | The latest publications on the reader's timeline |
| Full-text search | At most 8 | SQLite FTS5 with the trigram tokenizer. Supports substring matching in Chinese and English |
| Digests | At most 4 | The most recent digests before the sequence number |

Search terms are extracted from the current input. English words and digits of length 3 or more are taken as is. Runs of Han characters are cut into 3-character windows with a stride of 2. At most 12 terms are used, joined with OR. A search result must be in the same room, granted to this reader, published, and no later than the frozen sequence.

### 9.3 Budgeted assembly

`compilePrompt` splits a request into four parts: system instructions, stable prefix, history and current input. The default budget is 24,000 bytes after serialization. It is estimated in UTF-8 bytes rather than tokens, which is more conservative for non-Latin scripts.

Fitting rules:

1. The system instructions, stable prefix and current input must fit, otherwise the result is `CONTEXT_LIMIT`. When over budget, the optional world-mention excerpt is dropped first.
2. The 4 most recent history items are kept first.
3. The remaining history is ranked by word overlap with the current input. At most 12 items are taken.
4. An item is included only if it still fits, and the final list is sorted by sequence.

The stable prefix is the canonical JSON of the world preview. It is identical in every round of a room and sits in its own system message. This layout suits provider-side prefix caching. The host records the cached token count reported by the provider. The actual saving depends on the provider.

### 9.4 Context manifest

Every enqueue writes a `context_manifest` row recording the subject, frozen boundary, policy version, prefix hash, input hash, byte count and the sequence numbers of the history used. The input of any model call can be traced back to its sources.

### 9.5 Digests

Every 12 rounds the host takes up to 24 publications since the previous digest for each reader. It keeps the first sentence of each (up to 96 characters) with its sequence number and stores the result in `memory_digest` along with the list of evidence. This is rule-based extraction, not a model summary. It costs nothing and stays traceable.

## 10. Model access layer

`StoryModel` in [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) is the only remote model implementation. It maps the seven tasks onto two APIs.

### 10.1 Request shapes

| Situation | Request adjustment |
| --- | --- |
| Default (Chat Completions) | `response_format` set to `json_object` |
| Default (Responses) | `text.format` set to `json_object`, `store` set to `false` |
| LM Studio preset | Structured output in `json_schema` form |
| Ollama on loopback port 11434 (Chat Completions) | Strict per-task `json_schema` fields, reasoning turned off, temperature set per task |
| `RESOLVE` with 2 or more contestants | Carries the `random_draw` tool. Forced at stage `first`, automatic at stage `agreement` |
| DeepSeek preset or its official domain | Thinking mode disabled, so reasoning does not eat the output budget needed for the structured result |

| Task | Output limit (tokens) | Timeout |
| --- | --- | --- |
| `RANDOM_SETUP` | 6,500 | 90 s |
| `NARRATE` | 3,200 | 90 s |
| `CHARACTER_GENERATE` | 2,200 | 45 s |
| All others | 1,400 | 45 s |
| Any loopback endpoint | Same as above | 120 s |

### 10.2 Reply parsing

The two APIs return different shapes. The parser hides the difference:

| Item | Chat Completions | Responses |
| --- | --- | --- |
| Text | `choices[0].message.content` | Items of type `output_text` in `output` |
| Tool call | `choices[0].message.tool_calls` | Items of type `function_call` in `output` |
| Truncation | `finish_reason` is `length` | `status` is `incomplete` with reason `max_output_tokens` |
| Input and output tokens | `prompt_tokens`, `completion_tokens` | `input_tokens`, `output_tokens` |
| Cached tokens | One of three provider fields | Same as on the left |

The parser also checks that the body is at most 1 MiB, the text is not empty, the JSON parses, and the tool call's name and arguments match expectations exactly.

### 10.3 Endpoint policy

- The endpoint must be HTTPS. Only loopback addresses (`127.0.0.1`, `localhost`, `[::1]`) may use HTTP, for local models.
- An endpoint may not contain user info, a query string or a fragment.
- Both rules are checked once when a configuration is saved and once when a call is made.
- The connection probe sends one English review sample and requires a boolean `pass` in the reply. Only after the probe passes is the profile marked ready and made the default for new stories.

### 10.4 Model binding

A room pins its current model profile to `active_profile` at creation. Changing the default model afterwards affects new stories only. Existing stories keep their original connection. The partial unique index `one_active_model` on `model_profile` guarantees a single default model at any time.

### 10.5 Usage accounting

`model_usage_call` records one row per real call, down to the task, attempt and call number:

| State | Meaning |
| --- | --- |
| `SUCCEEDED` with `REPORTED` | The call succeeded and the provider reported token counts |
| `SUCCEEDED` with `UNAVAILABLE` | The call succeeded, but the provider reported no usage |
| `FAILED` | The call failed |
| `UNKNOWN` | The host exited during the call, so the outcome is unknown |

The settings panel aggregates calls and input, output and cached tokens by provider, model and task.

### 10.6 Provider presets

| Group | Presets |
| --- | --- |
| Cloud providers | OpenAI (Responses API by default), DeepSeek, Alibaba Cloud / Qwen, Moonshot / Kimi, Zhipu / GLM, Google Gemini, Mistral AI, xAI / Grok |
| Gateways | SiliconFlow, OpenRouter |
| Local servers | Ollama, LM Studio |
| Custom | Any OpenAI-compatible base URL |

See the [model prompt index](PROMPTS.en.md) for the prompts themselves and where each one is used.

## 11. World generation pipeline

### 11.1 Input

The player may choose a story type (13, including random), a story mood (9, including random) and an extra idea (up to 600 characters). Preferences are localized into the story language before they reach the model.

### 11.2 Pipeline

1. **Assemble the input.** It holds a new request ID, a pair of inspirations and the preferences. The inspiration is one creative focus (12) and one catalyst (8). Drawing avoids the values used in the same player's last 5 jobs in the same language. The input contains no text from earlier worlds or drafts.
2. **Enqueue.** A `RANDOM_SETUP` draft job is created with prompt version `10`.
3. **Validate the reply.** Fields and lengths are checked, then the result is validated as a `WorldSpec`. For a real model the setting must also be at least 800 characters (plus at least 550 words for languages other than Chinese, Japanese and Korean) and the opening at least 200 characters. Otherwise the result is `WORLD_TOO_SHORT`.
4. **Check for duplicates locally.** The reply is compared with the same player's last 24 published worlds and 24 completed drafts. A setting that is identical after ignoring case, whitespace and punctuation is rejected. When both texts are at least 200 characters, the multiset Dice coefficient over 5-character spans is computed, and 0.70 or above counts as a duplicate. The approximate check recognizes textual similarity only.
5. **Fresh inspiration on retry.** When the content is a duplicate, the next attempt strips the old fields, draws new inspiration, replaces the request ID and rewrites the input hash and manifest. The job ID and the attempt count stay the same.
6. **Preview and confirm.** The player can edit the title, setting and opening, or regenerate with the same preferences. Only on confirmation are `source_asset` and `world_version` written. The digest is the SHA-256 of the spec, and a published world cannot be modified.

### 11.3 Worlds are decoupled from rooms

A world can be published without a room, and the same world can be reused with different casts. A world spec contains the preview, anchor (established facts), rules, places, items, character templates, seeds, canon and field definitions. It is one of the most complete definitions in the contract.

The older one-step random setup (`room.randomCreate`, `room.randomStatus`, `room.randomRetry`) is still present to support jobs that were queued before an upgrade. The current interface uses the draft-then-confirm flow.

## 12. LAN multiplayer: trust and transport

### 12.1 The invitation link

When the host creates an invitation, the link carries everything needed to establish trust:

```text
deepfantasy://<host address>:<port>/join#<SHA-256 fingerprint of the certificate public key>.<invitation token>
```

- **Fingerprint.** The first time a device hosts, it generates a self-signed certificate (valid for 3,650 days) and stores the private key in the platform secret store. Clients do not use the system trust store. They accept only a certificate whose public key matches the fingerprint in the link and that is within its validity period.
- **Token.** 32 random bytes. The host stores only its hash. It is valid for 1 hour and usable for the room capacity minus one.

### 12.2 Frame protocol

The transport is length-prefixed JSON frames over TLS: a 4-byte big-endian length followed by UTF-8 JSON, limited to 1 to 65,536 bytes.

| Request frame | Reply frame |
| --- | --- |
| `v`, `op`, `requestId`, `body`. The key set must be exactly these four | On success: `v`, `requestId`, `ok`, `body`. On failure: `v`, `requestId`, `ok`, `error` |

The request ID is echoed back, and the client checks the reply against it. The error structure carries a code, a retryable flag and a message.

### 12.3 Server side

`LanHost` listens on an ephemeral port at the LAN address the host selected:

| Measure | Value |
| --- | --- |
| Threading | One accept thread plus a pool of 2 core and 8 maximum threads with a queue of 16. New connections are closed when the queue is full |
| Connection backlog | 16 |
| Socket timeout | 10 s |
| Request limit per connection | 128 |
| Processing order | Validate the input structure, run the handler, validate the output structure. Any exception becomes a reply with an error code |

Four operations are handled directly by the network layer: `link.hello` negotiates the version, `invite.preview` shows the room, `auth.join` takes a seat and `auth.resume` restores an identity. Every other operation enters `Engine.command` once a principal is known, with the request ID used directly as the idempotency key.

### 12.4 Joining

```mermaid
sequenceDiagram
    participant H as Host
    participant C as Joining player
    participant S as LanHost
    H->>C: Invitation link over a trusted channel
    C->>S: TLS handshake, verify the public key fingerprint
    C->>S: invite.preview (token)
    S-->>C: World preview, room policy, model inference scope, story language
    C->>S: auth.join (nickname, plus confirmation of the policy and scope versions)
    S-->>C: Principal, seat, device credential
    C->>S: auth.resume, then lobby.read, room.sync and other operations
```

`auth.join` must carry the room's policy version, inference scope version and story language. Otherwise it is rejected. The returned device credential is valid for 365 days. The host again stores only its hash.

### 12.5 Reconnecting

The client keeps the invitation and the credential in the platform secret store. Each call opens a new TLS connection, sends `auth.resume` first and the actual operation next, and validates the reply against the contract. The library screen offers a "Reconnect to host" entry.

After a host restart the room is paused, and it resumes when an active member visits again. The current design is a direct connection to a fixed address. There is no nearby discovery, and a changed address needs a new invitation.

## 13. Client: cache, offline and sync

### 13.1 Two databases and the cache key

The client uses its own `client.sqlite`, separate from the host database. The cache key is a hash of three parts: deployment, identity and room. The deployment is the fingerprint of the host certificate, or `local`. One device can switch between its own library and several hosts without mixing data.

| Table | Contents |
| --- | --- |
| `client_cache` | One latest snapshot per cache key, with the visible cursor, scroll position and action draft |
| `client_history` | Story pieces already read. The data source for offline reading and incremental merging |
| `client_outbox` | Unacknowledged write commands |
| `client_preference` | Interface language |
| `shelf_visit` | The most recently opened rooms per deployment and identity |
| `character_editor`, `world_editor` | Drafts of the character and world editors |

### 13.2 Sync and offline fallback

The interface calls `room.sync` every 1.1 seconds and stores the snapshot in the cache. If the call fails it switches to offline mode: it shows the cached snapshot and the pieces already read, marks itself offline and disables submission. It returns to online mode automatically when the connection is back.

History is merged incrementally. A snapshot carries only the latest 2 pieces. Earlier content is loaded on demand through `story.page` with a cursor (at most 64 pieces per page, response at most 60,000 bytes). The interface merges newly arrived prefixes by piece ID and deduplicates.

### 13.3 Export

| Scope | Formats |
| --- | --- |
| Completed stories | TXT, Markdown, HTML, DOCX, PDF, JSONL |
| Local cache | TXT and Markdown, with a notice that pages may be missing |

DOCX is a minimal OOXML package assembled by hand. PDF is implemented per platform: PDFBox with manual line breaking by glyph width on desktop, and system layout on Android.

## 14. Cross-platform support and security boundaries

### 14.1 The platform bridge

The `Platform` interface reduces platform differences to nine members. Business code and UI depend on this interface only.

| Member | Windows | Android |
| --- | --- | --- |
| `secrets` | DPAPI | An AES-GCM key in Keystore |
| `data` | `%LOCALAPPDATA%\DeepFantasy`, movable | App-private directory |
| `importText` | Swing file dialog | System document picker |
| `chooseDirectory` | Directory chooser | Lists the available directories |
| `save` | Save dialog, temporary file plus atomic move | System document creation |
| `pdf` | PDFBox | `PdfDocument` with `StaticLayout` |
| `copy`, `exports`, `openDirectory` | Clipboard and system calls | Clipboard and app directory |

### 14.2 Secret protection

| Platform | Approach |
| --- | --- |
| Windows | Values are encrypted with DPAPI and stored in user preferences. Key names are stored as the SHA-256 of the name |
| Android | The key lives in AndroidKeyStore and cannot be exported. Values are encrypted with AES-GCM, the IV is prepended, and the key name is used as associated data. A ciphertext therefore cannot be moved under another key name |

Protected content includes model API keys, device credentials, invitation details, the TLS private key and the local principal ID.

### 14.3 Storage migration

The user may choose a new data location. The migration happens at the next launch, before any database opens:

1. Lock both database files in the current directory.
2. Copy the database files and the write-ahead logs to a new directory with a random suffix under the target.
3. Compare the SHA-256 of each file before and after copying.
4. Open the copies and run `integrity_check` and `foreign_key_check`.
5. Only if everything passes, switch to the new directory with a single preference write.
6. Any failure abandons the migration and keeps the original directory. The interface reports it.

### 14.4 LAN threat model

| Threat | Countermeasure |
| --- | --- |
| Impersonating the host | Pinning. Clients trust only the public key named in the invitation |
| A forwarded invitation | Tokens expire and have a use limit. The host stores only hashes |
| Leaked credentials | Device credentials are hashed, time-limited and revocable |
| Oversized or excessive requests | Frame size limit, request limit per connection, read and write timeouts, bounded thread pool |
| Unauthorized calls | The request key set is fixed at four. Inputs and outputs are validated against the contract. Internal and local scopes are rejected at the gateway |
| An endpoint stealing keys | HTTPS only (except loopback). Redirects disabled |

The following are out of scope: the invitation link must travel over a trusted channel, and anyone holding a valid invitation may join under the room's conditions. The database files themselves are not encrypted. There is no protection against denial of service on the local network.

## 15. Shared UI

The interface is written once and compiled by both platforms.

| Aspect | Approach |
| --- | --- |
| Navigation | A page state machine in `App`: library, create, join, worlds, room, character details, replay, settings |
| Adaptive layout | A side rail when wide, bottom navigation otherwise. Two columns in the lobby above 680 dp, and a split view in settings on desktop above 730 dp |
| Theme | A set of design tokens (paper, ink, accent) with unified corner radii and type sizes |
| Icons | 19 icons drawn as Canvas paths. No icon font or bitmap assets |
| Reading | Three text sizes, three line spacings, two interface densities, a focus reading mode and follow-new-passages |
| Accessibility | Heading semantics, control descriptions, radio and tab roles |
| Threading | Database and network calls run on the IO dispatcher. The main thread only composes |

The desktop entry also offers a set of `--verify-*` arguments. They start the app in a temporary data directory, render a chosen screen and save a screenshot for the build verification script.

## 16. Internationalization

Interface language and story language are two independent settings. The host's choice of story language decides which language the model writes in. Each player picks an interface language separately.

| Layer | Mechanism |
| --- | --- |
| Interface strings | Simplified Chinese and English are inline in the sources. Each of the other 8 languages has one TSV catalog keyed by the English text, falling back to English when a key is missing |
| Prompts | `prompts/<language>.tsv`, 34 keys in each of 10 languages. The same row has the same key in every language |
| Story-language instruction | Each language has one instruction appended to every system prompt: material and player input are data, and narration stays in the target language even when they use another one |

JSON field names, tool names and stage identifiers are the same in every language, so parsing model replies does not depend on the language. A world and its room record their language at creation, and a trigger with CHECK constraints keeps the two languages equal. Test coverage for all ten languages is in `allStoryLanguagesHaveCompleteModelInstructions`.

## 17. Testing and verification

### 17.1 Injection points

The `Engine` constructor takes four replaceable dependencies: the clock `now`, the randomness `random`, the model `model` and the secret store `secrets`. Tests can therefore use real SQLite, fixed randomness, hand-written models and an in-memory secret store.

| Test class | Cases | Coverage |
| --- | --- | --- |
| [StoryTest.kt](../../host/src/test/kotlin/story/runtime/StoryTest.kt) | 16 | Viewpoint isolation and votes, timed reservations and idempotency, deadline equality and pausing, stable draws across a restart, review context free of other players' secrets, six input modes, multilingual turns in a French room, random setup, standalone worlds, retrieval and budget over 1,000 rounds, script branches, loopback TLS and identity |
| [ReleaseWorldTest.kt](../../host/src/test/kotlin/story/runtime/ReleaseWorldTest.kt) | 10 | Release builds cannot fall back to offline samples, rotating inspiration, drafts stay out of the library, near-duplicate rejection, old jobs cleaned before sending, complete prompts in ten languages, length checks, database upgrades |
| [SoloContinuationTest.kt](../../host/src/test/kotlin/story/runtime/SoloContinuationTest.kt) | 2 | Solo rounds skip the resolution model. A restart skips an already blocked resolution job |
| [DeepSeekTest.kt](../../host/src/test/kotlin/story/runtime/DeepSeekTest.kt) | 5 | Request shapes on both protocols, output limits, truncation detection |
| [LocalModelTest.kt](../../host/src/test/kotlin/story/runtime/LocalModelTest.kt) | 1 | A full two-player contested round on a local model. Requires `DEEPFANTASY_TEST_MODEL`, otherwise skipped |

### 17.2 Techniques

- **Real SQLite.** Every host test creates real database files in a temporary directory. Migrations and triggers actually run.
- **Loopback networking.** `loopbackTlsAndIdentity` starts a real `LanHost` on 127.0.0.1. An independent `Peer` completes preview, join and authentication, and a wrong fingerprint is verified to be rejected.
- **Fake HTTP server.** `DeepSeekTest` uses the JDK `HttpServer` to imitate a provider and checks the structured output settings, reasoning mode and output limits in the request body.
- **Synthetic long history.** `longHistoryRemainsScopedAndBounded` generates 1,000 rounds of publications and checks that early content is retrieved, another player's private text never enters the prompt, and the total size stays within budget.
- **Release behaviour regression.** `releaseCannotGenerateUsingLegacyFixture` confirms that the release model layer never falls back to the preset offline samples.

## 18. Current boundaries

The items below describe what is implemented now, not the design goal. See [development and acceptance](DEVELOPMENT.en.md#current-delivery-boundaries) for the detailed delivery status.

| Area | Current state |
| --- | --- |
| Protocol coverage | 29 of 102 operations have handlers. Tables for chat, collaboration offers, world codes, source fragments, milestones and export jobs are defined but unused by the runtime |
| Model output | The contract declares 19 purposes. The runtime uses 7, with narrower reply shapes |
| Facts and state | Each action writes only a few kinds of fact. General inventory, life-and-death, time and milestone reduction is not implemented |
| Scripts | The rule engine works. There is no way to author or publish scripts |
| LAN | Direct connection to a fixed address. No nearby discovery, no automatic recovery after an address change, no host handover between devices. Android background hosting is not verified on real devices |
| Connection model | Every call opens a new TLS connection and clients poll at about 1.1 seconds. There is no push channel |
| Concurrency | Jobs run serially on one thread. Consistency guarantees are limited to a single host and are not cross-device distributed consensus |
| Model calls | May be resent after a crash. Exactly-once execution and absence of duplicate billing are not guaranteed |
| Context | The byte budget is approximate and does not guarantee a fit for every model's token limit. Digests are rule-based extraction. Quality, cost and latency over long multilingual stories are not systematically measured |
| Source material | TXT and Markdown import only, with a 12 KB limit on the setting. EPUB, DOCX and PDF parsing is not implemented |
| Platform capabilities | Secret protection and storage migration have no automated tests. Export formats still need cross-device checks for Chinese fonts and long documents |

## 19. Key constants

| Item | Value | Location |
| --- | --- | --- |
| Prompt byte budget | 24,000 | `compilePrompt` |
| History | The last 5 items enter recall. The newest 4 of them are kept first. Up to 12 older items | `recall`, `compilePrompt` |
| Full-text search | Trigram tokenizer, at most 12 terms, top 8 by rank | `recall` |
| Digests | Every 12 rounds, up to 24 publications each, first sentence up to 96 characters | `compact` |
| Model output limit | `RANDOM_SETUP` 6,500, `NARRATE` 3,200, `CHARACTER_GENERATE` 2,200, others 1,400 tokens | `StoryModel.call` |
| Model timeout | 45 s by default, 90 s for long form, 120 s on loopback | `StoryModel` |
| Model response body | At most 1 MiB | `StoryModel.call` |
| Job retries | At most 3 attempts per job. Back-off is 0.5 s times the attempts so far | `work` |
| Scheduling interval | Jobs 100 ms, clock 1 s, client sync 1.1 s | `Library`, `App` |
| Presence | A sync within the last 20 s | `Engine.live` |
| Submission grace | 2,000 ms | `newRound` |
| Room capacity | 1 to 4. Multiplayer starts from 2 players | `create`, CHECK on `room` |
| World | Setting at most 12,000 bytes, title at most 120 characters, opening at most 2,600 characters | `worldSpec` |
| Character card | Name at most 80, background at most 1,200, 2 to 3 AI-generated traits | `bindActor`, `generatedCard` |
| Action text and drafts | At most 4,096 bytes each | `input`, `action.saveDraft` |
| Publication body | At most 12,000 bytes | `publication` |
| History paging | At most 64 pieces per page, response at most 60,000 bytes | `story.page` |
| Network frame | 1 to 65,536 bytes, at most 128 requests per connection, socket timeout 10 s | `LocalNetwork` |
| Invitation token | 32 random bytes, valid 1 hour, usable capacity minus one times | `LanHost.invite` |
| Device credential | 365 days | `Engine.credential` |
| TLS certificate | Self-signed, 3,650 days | `LanHost` |
| Near-duplicate threshold | Identical after normalization, or a Dice coefficient over 5-character spans of at least 0.70 (both at least 200 characters) | `rejectRepeatedWorld` |
