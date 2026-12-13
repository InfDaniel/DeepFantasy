# DeepFantasy 技术架构与实现

**简体中文** · [English](../en/ARCHITECTURE.en.md)

[开发与验收](DEVELOPMENT.zh-CN.md) · [模型提示词索引](PROMPTS.zh-CN.md)

本文依据 0.0.1 源码整理，面向需要理解、维护和扩展项目的开发者，重点说明各部分的实现机制、设计取舍和当前的实现程度。协议文件里出现的数据结构或操作并不等于对应功能已经完成；契约与实现之间的差距集中在 [3.4](#34-契约与实现的对应) 和 [18](#18-当前边界) 两节说明。

## 目录

- [1. 系统概览](#1-系统概览)
- [2. 工程结构与构建](#2-工程结构与构建)
- [3. 契约层](#3-契约层)
- [4. 权威状态存储](#4-权威状态存储)
- [5. 命令网关：并发控制与幂等](#5-命令网关并发控制与幂等)
- [6. 轮次引擎](#6-轮次引擎)
- [7. 模型作业队列](#7-模型作业队列)
- [8. 分阶段裁定：模型与确定性内核的分工](#8-分阶段裁定模型与确定性内核的分工)
- [9. 记忆、隐私与上下文预算](#9-记忆隐私与上下文预算)
- [10. 模型接入层](#10-模型接入层)
- [11. 世界生成管线](#11-世界生成管线)
- [12. 局域网多人：信任与传输](#12-局域网多人信任与传输)
- [13. 客户端：缓存、离线与同步](#13-客户端缓存离线与同步)
- [14. 跨平台与安全边界](#14-跨平台与安全边界)
- [15. 共享界面](#15-共享界面)
- [16. 国际化](#16-国际化)
- [17. 测试与验证](#17-测试与验证)
- [18. 当前边界](#18-当前边界)
- [19. 关键常量速查](#19-关键常量速查)

## 1. 系统概览

### 1.1 定位

DeepFantasy 是面向 Windows x64 与 Android 12+ 的本地优先 AI 互动小说工作台。一个故事对应一个房间，由一台设备上的宿主引擎持有权威状态：单人时客户端在同一进程内直接调用宿主，多人时其他设备通过局域网连接房主，容量 1–4 人。

核心原则是**模型负责语言，宿主负责状态**。外部大模型只做三件事：理解玩家输入、指出哪些行动在竞争、按玩家视角续写叙事。行动是否有效、谁赢得竞争、哪些事实成立、结果何时对谁可见，全部由宿主代码决定并落盘，因此断线、重启和模型故障都有对应的恢复路径。

### 1.2 规模

| 维度 | 数量 |
| --- | --- |
| Kotlin 主源码 | 约 4,900 行，6 个模块（行宽较大，密度高） |
| 协议契约 | [contract_v1.json](../../contracts/src/main/resources/contracts/contract_v1.json) 11,226 行：320 个结构定义、102 个操作 |
| 数据库脚本 | 宿主 57 张表、43 个触发器、261 条 CHECK；客户端 5 张表 |
| 自动化测试 | 34 个 JUnit 用例，其中 33 个默认运行 |
| 语言 | 界面 10 种，故事语言 10 种，两者独立 |

### 1.3 技术能力总览

| 技术能力 | 实现机制 | 主要代码 | 验证 |
| --- | --- | --- | --- |
| 契约驱动 | 一份 JSON Schema 契约约束本地调用与网络帧的输入输出，并为数据库的 JSON 列声明结构；自研校验器在网关出入口各执行一次 | [Protocol.kt](../../contracts/src/main/kotlin/story/contracts/Protocol.kt)、[Gateway.kt](../../host/src/main/kotlin/story/runtime/Gateway.kt) | 所有宿主测试都经由 `Engine.command` |
| 单写者事务内核 | SQLite 单连接、`BEGIN IMMEDIATE`、WAL、`synchronous=FULL`、文件锁、STRICT 表 | [Database.kt](../../host/src/main/kotlin/story/runtime/Database.kt) | `stableDrawAcrossRestart` |
| 以数据库约束承载不变量 | 261 条 CHECK、101 处外键、43 个触发器、7 个部分唯一索引 | [host_v1.sql](../../contracts/src/main/resources/contracts/host_v1.sql) | 同上，并断言 `foreign_key_check` 为空 |
| 乐观并发与幂等 | 修订号、控制版本、计时窗口、票据四类令牌；三处幂等回执 | [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt)、[Library.kt](../../client/src/main/kotlin/story/client/Library.kt) | `reservedDeadlineAndIdempotence` |
| 可恢复的模型作业 | 事务内租约、事务外模型 I/O、事务内应用；分类错误与有界重试；启动时回收遗留租约 | [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) | `reopensAnExistingSoloTurnWithBlockedResolve` |
| 宿主掌握随机性 | 模型只能通过 `random_draw` 工具申请抽样，数值由宿主的 `SecureRandom` 产生并持久化 | [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt)、[Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) | `stableDrawAcrossRestart` |
| 逐读者可见性 | 发布物与阅读权分表；历史、快照、检索和提示词全部按读者授权过滤 | [Memory.kt](../../host/src/main/kotlin/story/runtime/Memory.kt)、[Engine.kt](../../host/src/main/kotlin/story/runtime/Engine.kt) | `panicDoesNotSeeWorldSecret`、`longHistoryRemainsScopedAndBounded` |
| 预算化上下文组装 | 24,000 字节预算、稳定前缀、逐条装填、上下文清单留痕 | [Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt) | `longHistoryRemainsScopedAndBounded` |
| 输入意图分类 | 复用审核调用区分动作、台词、心理、沉默和混合输入，私密输入不参与竞争 | [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt)、[Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) | `worldCharactersKeepTheirOwnViewpointAndUnspokenReactionsStayPrivate` |
| 声明式剧本规则 | 谓词 DSL、分支一次性命中、不动点求值、结局候选 | [Scripts.kt](../../host/src/main/kotlin/story/runtime/Scripts.kt) | `deterministicScriptBranches` |
| 双序号原子发布 | `head_seq` 与 `visible_seq` 分离，全部叙事完成后在同一事务发布 | [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) | `privacyAndVote` |
| 局域网信任引导 | 自签证书加 SPKI 指纹固定、哈希令牌、长度前缀帧、有界线程池 | [LocalNetwork.kt](../../host/src/main/kotlin/story/connect/LocalNetwork.kt) | `loopbackTlsAndIdentity` |
| 双协议模型适配 | Chat Completions 与 Responses 统一解析；按提供商调整结构化输出、思考模式和输出上限 | [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) | [DeepSeekTest.kt](../../host/src/test/kotlin/story/runtime/DeepSeekTest.kt) 5 例 |
| 世界生成质量闸门 | 篇幅校验、本地近重复检测、灵感轮换、重试换种子 | [WorldGeneration.kt](../../host/src/main/kotlin/story/runtime/WorldGeneration.kt)、[RandomStories.kt](../../domain/src/main/kotlin/story/domain/RandomStories.kt) | [ReleaseWorldTest.kt](../../host/src/test/kotlin/story/runtime/ReleaseWorldTest.kt) 10 例 |
| 十语言三层分离 | 界面文案、提示词目录、故事语言指令各自独立 | [Languages.kt](../../domain/src/main/kotlin/story/domain/Languages.kt) | `allStoryLanguagesHaveCompleteModelInstructions` |
| 平台密钥保护 | Windows DPAPI；Android Keystore AES-GCM 并以键名作附加认证数据 | [Main.kt](../../desktopApp/src/main/kotlin/story/desktop/Main.kt)、[MainActivity.kt](../../androidApp/src/main/java/story/android/MainActivity.kt) | 无自动化用例 |
| 可测试性 | 时钟、随机源、模型、密钥存储四个注入点；测试使用真实 SQLite | [Engine.kt](../../host/src/main/kotlin/story/runtime/Engine.kt) | 全部用例 |

### 1.4 总体结构

```mermaid
flowchart TB
    subgraph HOSTDEV["主持设备（Windows 或 Android）"]
        direction TB
        UI["共享 Compose 界面"]
        LIB["客户端 Library<br>缓存 · 发件箱 · 平台接口"]
        CACHE[("客户端 SQLite")]
        LAN["LanHost<br>TLS 服务"]
        GW["命令网关<br>契约校验 · 幂等回执"]
        ENG["宿主 Engine<br>轮次 · 可见性 · 裁定"]
        JOBS["模型作业队列"]
        DB[("宿主 SQLite<br>WAL 单写者")]
        SEC["平台密钥存储"]
        UI --> LIB
        LIB -->|"进程内调用"| GW
        LIB --> CACHE
        LAN --> GW
        GW --> ENG
        ENG --> DB
        JOBS --> DB
        ENG --> JOBS
        ENG --> SEC
        LAN --> SEC
    end
    PEER["其他设备<br>同一套界面与 Library"] -->|"邀请链接 · TLS · 长度前缀 JSON 帧"| LAN
    JOBS -->|"HTTPS 或回环 HTTP"| MODEL["模型服务<br>Chat Completions 或 Responses"]
```

本机调用和网络调用进入同一个命令网关，所以单人与多人共用同一套规则。图中「其他设备」到 `LanHost` 的箭头表示经网络层进入宿主，实际承载连接的是 [LocalNetwork.kt](../../host/src/main/kotlin/story/connect/LocalNetwork.kt) 中的 `LanHost` 与 `Peer`。

## 2. 工程结构与构建

### 2.1 模块与依赖方向

```mermaid
flowchart LR
    DESK["desktopApp"] --> CLIENT["client"]
    AND["androidApp"] --> CLIENT
    CLIENT --> HOST["host"]
    HOST --> DOMAIN["domain"]
    DOMAIN --> CONTRACTS["contracts"]
    DESK -. "编译共享界面源码" .-> SHARED["client/src/sharedUi"]
    AND -. "编译共享界面源码" .-> SHARED
    DESK -. "提供 SQLite 驱动" .-> HOST
    AND -. "提供 SQLite 驱动" .-> HOST
```

| 模块 | 职责 | 主要内容 | 规模 |
| --- | --- | --- | --- |
| `contracts` | 协议操作定义、JSON Schema 校验器、数据库脚本 | [Protocol.kt](../../contracts/src/main/kotlin/story/contracts/Protocol.kt)、[contract_v1.json](../../contracts/src/main/resources/contracts/contract_v1.json)、[host_v1.sql](../../contracts/src/main/resources/contracts/host_v1.sql)、[host_v2.sql](../../contracts/src/main/resources/contracts/host_v2.sql)、[client_v1.sql](../../contracts/src/main/resources/contracts/client_v1.sql) | 80 行 Kotlin，11,226 行 JSON，981 行 SQL |
| `domain` | 世界与角色结构、提示词组装、灵感目录、语言指令 | [Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt)、[RandomStories.kt](../../domain/src/main/kotlin/story/domain/RandomStories.kt)、[CharacterCreation.kt](../../domain/src/main/kotlin/story/domain/CharacterCreation.kt)、[WorldPreferences.kt](../../domain/src/main/kotlin/story/domain/WorldPreferences.kt)、[Languages.kt](../../domain/src/main/kotlin/story/domain/Languages.kt) | 约 244 行 |
| `host` | 权威状态、命令分发、轮次、作业队列、记忆、剧本规则、模型适配、局域网通信 | [runtime/](../../host/src/main/kotlin/story/runtime/)、[Models.kt](../../host/src/main/kotlin/story/agent/Models.kt)、[LocalNetwork.kt](../../host/src/main/kotlin/story/connect/LocalNetwork.kt) | 约 1,320 行 |
| `client` | 进程内与远端调用入口、缓存、发件箱、导出、平台接口 | [Library.kt](../../client/src/main/kotlin/story/client/Library.kt)、[Storage.kt](../../client/src/main/kotlin/story/client/Storage.kt)、[ModelProviders.kt](../../client/src/main/kotlin/story/client/ModelProviders.kt)、[WorkspacePreferences.kt](../../client/src/main/kotlin/story/client/WorkspacePreferences.kt) | 约 453 行 |
| `client` 共享界面 | 桌面与 Android 共用的 Compose 界面 | [ui/](../../client/src/sharedUi/kotlin/story/ui/) 下 11 个文件 | 约 2,450 行 |
| `desktopApp` | Windows 入口、DPAPI、文件对话框、PDF、安装包 | [Main.kt](../../desktopApp/src/main/kotlin/story/desktop/Main.kt) | 约 215 行 |
| `androidApp` | Android 入口、Keystore、文档选择器、PDF | [MainActivity.kt](../../androidApp/src/main/java/story/android/MainActivity.kt) | 约 115 行 |

### 2.2 构建设计

- **纯 JVM 引擎。** `contracts`、`domain`、`host`、`client` 都是普通 JVM 库。`host` 对 SQLite 驱动只声明 `compileOnly`，由两个平台应用分别提供 JVM 版和 Android 版的 AndroidX Bundled SQLite 2.5.2。同一份引擎代码和 SQL 运行在两个平台上，宿主测试因此可以在 JVM 上直接使用真实 SQLite。
- **共享界面的复用方式。** 界面源码位于 `client/src/sharedUi/kotlin`，由 `desktopApp` 和 `androidApp` 各自作为额外源目录编译，没有引入多平台插件。桌面端使用 Compose Multiplatform 1.9.1，Android 端使用 Compose Material 1.9.3。
- **工具链。** Kotlin 2.2.20、Gradle 8.13、AGP 8.9.2；JDK 21 工具链编译，字节码目标为 JVM 11。
- **可复现依赖。** `lockAllConfigurations()` 配合每个模块的 `gradle.lockfile`；仓库只在 [settings.gradle.kts](../../settings.gradle.kts) 声明并启用 `FAIL_ON_PROJECT_REPOS`；Gradle 发行版带 SHA-256 校验。
- **Android。** 模块通过 `-Pandroid=true` 按需加入构建；`minSdk` 31、`targetSdk` 35；清单只申请 `INTERNET` 权限并关闭 `allowBackup`。
- **Windows。** Compose 的 `packageMsi`（WiX）配合 jlink 裁剪运行时（`java.naming`、`jdk.crypto.ec`、`java.management`、`jdk.unsupported`）；固定的 `upgradeUuid` 支持覆盖升级。
- **交付脚本。** [build.ps1](../../build.ps1) 依次运行测试、生成桌面分发目录与 MSI、构建 Android 安装包，复制到 `dist` 时逐一比对哈希并生成 `SHA256SUMS.txt`。[verify-build.ps1](../../verify-build.ps1) 核对清单、校验 APK 签名与 16 KB 对齐；带 `-LaunchDesktop` 时启动打包后的程序，渲染 11 个界面截图并检查画面非空白。

## 3. 契约层

### 3.1 一份契约，四个用途

[contract_v1.json](../../contracts/src/main/resources/contracts/contract_v1.json) 是整个项目的单一事实源，采用 JSON Schema 2020-12 方言。

| 区块 | 规模 | 内容 |
| --- | --- | --- |
| `$defs` | 320 个定义 | 数据类型，以及每个操作各自的输入与输出结构 |
| `x-operations` | 102 个操作 | 每个操作给出模块编号、作用域、输入引用、输出引用 |
| `x-model-outputs` | 19 种用途 | 模型回复的声明结构 |
| `x-storage-json` | 52 个列 | 数据库中 JSON 文本列的声明结构。运行时由 CHECK 约束保证其为合法 JSON |

操作按作用域分为四类，只有前两类可以出现在网络帧里。根定义 `WireRequest` 是一个 `oneOf`，恰好枚举这 69 个操作，内部操作和本地操作不在其中；网关在运行时还会再检查一次作用域。

| 作用域 | 数量 | 含义 |
| --- | --- | --- |
| `W` | 51 | 写命令，需要认证，受幂等回执保护 |
| `R` | 18 | 读命令 |
| `I` | 20 | 宿主内部操作 |
| `L` | 13 | 设备本地操作，例如模型配置与存储迁移 |

每个操作的 `module` 编号与 SQL 脚本里的段落注释（`-- 01` 至 `-- 14`）相互对应，便于在契约和表结构之间对照。

### 3.2 自研校验器

[Protocol.kt](../../contracts/src/main/kotlin/story/contracts/Protocol.kt) 中的 `Contract.matches` 是一个约 40 行的递归校验器，没有引入 JSON Schema 库。它实现的关键字恰好覆盖契约使用的全部关键字：

| 类别 | 关键字 |
| --- | --- |
| 组合 | `$ref`、`oneOf`、`anyOf`、`allOf`、`not`、`if` / `then` / `else` |
| 类型与取值 | `type`、`const`、`enum` |
| 字符串 | `minLength`、`maxLength`（按码点计数，对中文公平）、`pattern` |
| 数值 | `minimum`、`maximum` |
| 数组 | `items`、`minItems`、`maxItems`、`uniqueItems` |
| 对象 | `properties`、`required`、`additionalProperties`、`minProperties` |

校验发生在四个位置，本机与网络走同一条路：

1. `Engine.command`：查操作定义、检查作用域、校验输入、执行、校验输出。
2. `LanHost.serve`：处理前校验输入，回复前校验输出。
3. `Peer.call`：客户端收到回复后再按输出结构校验一次。
4. `domain`：世界规格与角色卡在发布和绑定前按 `WorldSpec`、`CharacterCard` 校验。

### 3.3 规范化与哈希

`canonical()` 把 JSON 对象的键排序后紧凑输出，`hash()` 计算 SHA-256。两者合起来给任意结构一个稳定摘要，在全项目中承担四件事：

| 用途 | 位置 |
| --- | --- |
| 世界版本摘要 `world_version.digest` | `publishWorld` |
| 冻结行动列表的 `lock_hash`，计划表以它为外键 | `maybeLock` |
| 幂等请求摘要 `command_receipt.request_hash` | `Engine.command`、`Library.send` |
| 模型任务输入摘要 `input_hash` | `enqueue` |

### 3.4 契约与实现的对应

契约是超集。102 个操作中有 29 个经由命令网关处理，占网络可达操作（69 个）的 42%。

| 作用域 | 已接入 | 操作 |
| --- | --- | --- |
| `W` | 19 / 51 | `room.create`、`room.start`、`room.randomCreate`、`room.randomRetry`、`character.prepare`、`character.confirm`、`action.begin`、`action.submit`、`action.wait`、`action.hesitate`、`action.saveDraft`、`round.closeSubmissions`、`ending.propose`、`ending.vote`、`job.retry`、`world.manage`、`link.hello`、`auth.join`、`auth.resume` |
| `R` | 10 / 18 | `room.sync`、`room.list`、`room.randomStatus`、`lobby.read`、`character.readDraft`、`action.status`、`action.readDraft`、`story.page`、`world.library`、`invite.preview` |

其余操作的情况：

- `I` 作用域不经命令网关，运行时调用会被拒绝。其中 14 个有等价的内部函数，只是没有按操作名路由：

| 契约操作 | 等价实现 |
| --- | --- |
| `round.lock` | `maybeLock` |
| `resolve.plan`、`resolve.commit` | `PLAN`、`RESOLVE` 任务与 `commitTurn` |
| `random.draw` | `draw` |
| `ending.seal` | `seal` |
| `room.presence` | `touch`，由 `lobby.read` 与 `room.sync` 顺带调用 |
| `round.expire` | `clock` |
| `script.evaluate` | `evaluateScript` |
| `story.publish` | `publication`、`finishPublication` |
| `knowledge.grant` | `commitTurn` 写入 `knowledge` |
| `agent.enqueue`、`agent.claim`、`agent.finish` | `enqueue`，以及 `work` 的租约与应用阶段 |
| `view.context` | `recall`、`compilePrompt` 与 `context_manifest` |

- `L` 作用域由 `Library` 的进程内函数承担，例如 `configure` 对应 `model.configure`、`send` 对应 `client.send`、`snapshot` 对应 `client.apply`。
- `x-model-outputs` 声明了 19 种模型用途和较丰富的回复结构。运行时实际入队 7 种用途，并使用更窄的回复结构：`REVIEW` 返回 `pass` 与 `mode`，`PLAN` 返回 `contestants`，`RESOLVE` 返回 `draw`，叙事类返回 `text`。契约中更完整的结构是为后续能力预留的，当前代码不产出。

## 4. 权威状态存储

### 4.1 并发模型

[Database.kt](../../host/src/main/kotlin/story/runtime/Database.kt) 把 SQLite 配置成进程内的单写者内核：

| 手段 | 作用 |
| --- | --- |
| 单连接，所有方法 `@Synchronized` | 一个进程内读写完全串行，不存在两条语句交错 |
| `BEGIN IMMEDIATE` | 事务开始即取得写锁，不会在事务中途因锁升级失败 |
| `journal_mode=WAL` | 写入先进入预写日志，崩溃后可恢复到一致状态 |
| `synchronous=FULL` | 每次提交都同步到磁盘 |
| `foreign_keys=ON` 加 `STRICT` 表 | 外键由数据库执行；列类型严格匹配 |
| `.lock` 文件上的 `tryLock` | 同一个数据库文件不能被两个实例同时打开 |

所有查询都使用绑定参数，用户输入不进入 SQL 文本。读出的列统一为字符串，由 `Row.n()` 等辅助函数转换，类型正确性由 STRICT 表在写入时保证。

### 4.2 用数据库约束承载不变量

规则不只写在 Kotlin 里。[host_v1.sql](../../contracts/src/main/resources/contracts/host_v1.sql) 用 261 条 CHECK、101 处外键、43 个触发器和 7 个部分唯一索引，把关键不变量下沉到数据库。即使某条代码路径漏了判断，写入也会被拒绝。

| 不变量 | 表达方式 |
| --- | --- |
| 已发布的世界、剧本、计划、事件不可修改或删除 | 10 个 `immutable_*` 触发器 |
| 房间的模式、风格、语言、世界、剧本、容量创建后固定 | 触发器 `room_fixed` |
| 容量 1–4；单人容量为 1；多人至少 2 人开场；剧本风格与 `script_id` 一致；`visible_seq` 不超过 `head_seq` | `room` 表上的 CHECK |
| 每个房间同时只有一个未结束的轮次 | 部分唯一索引 `one_open_round` |
| 同一主体、同一谓词只有一条现行事实 | 部分唯一索引 `one_current_fact` |
| 随机结果一旦产生就不能改 | 触发器 `sealed_roll`，加 `value < upper_bound` 的 CHECK |
| 一个房间只有一个结局；同一时间只有一个进行中的表决；表决需要全部合格者同意 | `ending` 的 `UNIQUE(room_id)`、`ending_one_open`、触发器 `guard_ending_insert` 与 `ending_frozen` |
| 最终死亡不可逆；退役席位不可恢复 | 触发器 `final_death_is_terminal`、`retired_permanent` |
| 跨表引用必须属于同一房间 | 22 个 `guard_*` 触发器，覆盖席位、成员、角色、行动点、知识等 |
| JSON 列必须是合法 JSON | 48 处 `json_valid()` CHECK |
| 哈希列必须是 64 位小写十六进制 | `length(x)=64 AND x NOT GLOB '*[^0-9a-f]*'` |

57 张表按领域划分如下，运行时代码实际读写其中 33 张：

| 领域 | 表 |
| --- | --- |
| 身份与准入 | `principal`、`device_auth`、`invite`、`recovery_ticket`、`host_node` |
| 世界与素材 | `source_asset`、`fragment`、`stored_blob`、`world_version`、`world_shelf`、`world_draft`、`world_code`、`asset_grant` |
| 剧本 | `script_version`、`script_rule`、`script_mark` |
| 房间与席位 | `room`、`member`、`seat`、`manager_offer`、`random_launch` |
| 角色 | `role_draft`、`entry_decision`、`actor`、`control_log` |
| 轮次与行动 | `game_round`、`action_point`、`submission`、`action_input`、`private_draft` |
| 模型 | `model_profile`、`model_job`、`model_usage_call`、`memory_digest` |
| 裁定与事实 | `resolution_plan`、`random_check`、`story_event`、`item`、`fact`、`milestone` |
| 终局 | `ending_request`、`ending` |
| 知情与发布 | `knowledge`、`publication`、`reader_grant`、`delivery`、`published_view`、`reading_mark`、`team_presence` |
| 协作 | `chat`、`offer` |
| 运维 | `export_job`、`command_receipt`、`checkpoint`、`issue`、`metric`、`task_outbox` |

另有 5 张表在引擎启动时以 `CREATE TABLE IF NOT EXISTS` 建立：`active_profile`（房间绑定的模型配置）、`window_ticket`（计时窗口票据）、`model_attempt_result`（暂停期间暂存的模型结果）、`context_manifest`（上下文清单）和全文检索虚表 `story_search`。

### 4.3 核心数据模型

```mermaid
erDiagram
    WORLD_VERSION ||--o{ ROOM : "被引用"
    ROOM ||--o{ SEAT : "席位"
    ROOM ||--o{ MEMBER : "成员"
    SEAT |o--o| ACTOR : "绑定"
    ROOM ||--o{ GAME_ROUND : "轮次"
    GAME_ROUND ||--o{ ACTION_POINT : "行动窗口"
    ACTION_POINT ||--o{ ACTION_INPUT : "输入版本"
    ACTION_POINT ||--o{ SUBMISSION : "预留"
    GAME_ROUND ||--o| RESOLUTION_PLAN : "锁定计划"
    RESOLUTION_PLAN ||--o{ RANDOM_CHECK : "抽样"
    GAME_ROUND ||--o{ STORY_EVENT : "事件"
    STORY_EVENT ||--o{ FACT : "产生"
    FACT ||--o{ KNOWLEDGE : "知情"
    ROOM ||--o{ PUBLICATION : "发布物"
    PUBLICATION ||--o{ READER_GRANT : "阅读权"
    ROOM ||--o{ MODEL_JOB : "模型任务"
```

一个回合的结果分成四层保存，每层回答一个不同的问题：

| 层 | 表 | 回答的问题 |
| --- | --- | --- |
| 事件 | `story_event` | 发生过什么。只追加、不可修改，按房间内序号唯一，可以引用产生它的抽样记录 |
| 事实 | `fact` | 哪些陈述在哪段时间成立。`start_seq` 与 `end_seq` 构成序号区间，同一主体和谓词只有一个现行值 |
| 知情 | `knowledge` | 某个角色在哪个序号得知某条事实 |
| 发布物 | `publication` 加 `reader_grant` | 某位读者能读到哪些文本 |

`publication` 按 `source_key`（轮次、读者、类型）在房间内唯一，天然幂等；`reader_grant.prev_id` 为每位读者串起一条时间线，客户端离线阅读时沿它向前翻。

### 4.4 迁移与启动恢复

迁移脚本放在契约资源目录，按 `user_version` 逐级执行：

| 版本 | 内容 |
| --- | --- |
| 0 → 1 | 执行 `host_v1.sql` 或 `client_v1.sql` |
| 1 → 2（仅宿主） | `host_v2.sql` 替换触发器 `random_launch_room_guard`，放宽随机开局对房间准备模式的限制 |
| 2 → 3（宿主），1 → 2（客户端） | 语言扩展：重建 `world_version`、`room`、`client_preference`，把语言 CHECK 从两种放宽到十种 |

语言扩展按 SQLite 官方建议的流程执行：关闭外键，在建新表、复制数据、删除旧表、改名之后重建相关的索引和触发器，最后运行 `foreign_key_check`，任何一步失败都回滚。[oldDatabaseUpgradesWithoutLosingWorldsAndAcceptsNewLanguages](../../host/src/test/kotlin/story/runtime/ReleaseWorldTest.kt) 用一份带旧世界的 v1 数据库验证这条升级路径。

脚本执行器按行切分语句：以分号结尾的行视为一条语句的结束。因此触发器体都写在同一行里，这是阅读 SQL 时需要注意的约定。

每次打开引擎时还会做一次恢复：

| 启动时的修正 | 原因 |
| --- | --- |
| `model_job` 中遗留的 `LEASED` 转为 `RETRY` | 上次运行在模型调用期间退出 |
| `model_usage_call` 中遗留的 `PENDING` 标为 `UNKNOWN` | 这次调用可能已经计费，但结果丢失 |
| 运行中或已封存的房间标记 `pause='RESTART'` | 等待玩家重新访问后恢复计时 |
| 进行中的终局表决置为 `CANCELLED` | 表决依赖的在线集合已经失效 |

## 5. 命令网关：并发控制与幂等

### 5.1 命令管线

```mermaid
flowchart LR
    IN["调用：进程内或网络帧"] --> OP["查操作定义与作用域"]
    OP --> VI["校验输入结构"]
    VI --> TX["BEGIN IMMEDIATE"]
    TX --> RC{"回执已存在？"}
    RC -->|"请求摘要一致"| HIT["返回原结果"]
    RC -->|"请求摘要不同"| STALE["拒绝 STALE"]
    RC -->|"无回执"| DISP["dispatch 处理"]
    DISP --> VO["校验输出结构"]
    VO --> WR["写入回执并提交"]
```

写命令和它的回执在同一个事务里提交，所以「执行了但没记回执」或「记了回执但没执行」都不会发生。本地调用和网络调用共用这条管线，区别只是身份从哪里来：本地调用使用本机主体，网络调用使用 `auth.resume` 换来的主体。

### 5.2 乐观并发令牌

宿主不为行动加锁，而是要求每个请求带回它所基于的版本。任何一项不匹配都返回 `STALE` 或 `LATE`，客户端刷新快照后重试，草稿不会丢。

| 令牌 | 所在位置 | 防止的问题 |
| --- | --- | --- |
| `revision` | 行动点、角色草稿、房间 | 基于过期版本的写入 |
| `controlRev` | 行动点与输入 | 控制权变更之前发出的旧请求 |
| `window` | 行动点，对应 `timer_epoch` | 跨轮次重放 |
| `ticket` | 每轮为每个行动点生成一枚随机票据 | 没有同步过当前局面的提交 |
| `sentMs` | 客户端自报的已用时间 | 与宿主计时交叉核对 |
| `visibleSeq` | 终局提议 | 基于旧局面提议结局 |

### 5.3 三处幂等

| 位置 | 机制 |
| --- | --- |
| 宿主命令 | `command_receipt` 以（主体、请求 ID）唯一，保存请求摘要与完整结果。相同 ID、相同内容返回原结果；相同 ID、不同内容拒绝 |
| 加入房间 | `auth.join` 的结果以（令牌、请求 ID、请求体）的摘要暂存在宿主密钥存储。网络重试返回同一份凭据，不会多占一个席位 |
| 客户端发件箱 | `client_outbox` 以请求摘要去重。内容相同的待发命令复用同一个请求 ID，网络失败后再次发送时宿主直接返回回执 |

### 5.4 错误码

所有业务拒绝都抛出带错误码的 `Rejected`，网络层把它原样放进回复。

| 错误码 | 含义 |
| --- | --- |
| `AUTH_REQUIRED` | 网络调用没有有效凭据 |
| `ACCESS_DENIED` | 不是房间成员、不是房主，或作用域不允许 |
| `STALE` | 版本、修订号或请求摘要不匹配 |
| `LATE` | 超出行动窗口 |
| `ROUND_LOCKED` | 轮次不在收集阶段，或已经关闭提交 |
| `ROOM_FULL` | 没有空席，或已经开场 |
| `CHARACTER_TAKEN` | 这个姓名已由其他玩家扮演 |
| `UNSUPPORTED` | 契约中有定义，但没有处理程序 |
| `INVALID_INPUT` | 结构校验失败 |
| `MODEL_*`、`WORLD_*`、`CONTEXT_LIMIT` | 模型与世界生成相关，见第 10、11 节 |

## 6. 轮次引擎

### 6.1 状态机

```mermaid
stateDiagram-v2
    [*] --> LOBBY
    LOBBY --> COLLECTING: room.start
    COLLECTING --> LOCKED: 所有应行动的角色就绪
    LOCKED --> RESOLVING: 计划写入 resolution_plan
    RESOLVING --> RENDERING: 事实提交，head_seq 前进
    RENDERING --> COLLECTING: 叙事统一发布，visible_seq 追平
    COLLECTING --> EPILOGUE: 全员同意终局
    EPILOGUE --> DONE: 尾声发布
    DONE --> [*]
```

阶段记录在 `room.phase` 上，与 `game_round.state` 的对应关系如下：

| `room.phase` | `game_round.state` | 含义 |
| --- | --- | --- |
| `LOBBY` | 无轮次 | 等待玩家入席并确认角色 |
| `COLLECTING` | `COLLECTING` | 收集行动 |
| `LOCKED` | `LOCKED` | 行动列表已冻结，等待识别竞争 |
| `RESOLVING` | `RESOLVING` | 计划已落库，等待裁定与抽样 |
| `RENDERING` | `COMMITTED` | 事实已提交，正在为每位玩家生成叙事 |
| `COLLECTING` | 上一轮 `PUBLISHED`，新一轮 `COLLECTING` | 叙事统一发布，开启下一轮 |
| `EPILOGUE` | 未结束的轮次直接置为 `PUBLISHED` | 生成尾声 |
| `DONE` | — | 故事完成 |

模式中还为自动推进和无行动阶段预留了 `OPENING`、`AUTO`、`NO_ACTION`，当前代码不写入这些值。

### 6.2 计时模型

限时轮次里，每个行动点维护自己的时间账本，而不是一个简单的截止时间戳：

| 字段 | 作用 |
| --- | --- |
| `remaining_ms` | 上次落盘时的剩余时间 |
| `checkpoint_ms` | 落盘时刻。运行中的剩余时间等于 `remaining_ms` 减去距落盘时刻的流逝 |
| `grace_left_ms` | 剩余的宽限时间，默认 2,000 毫秒 |
| `clock_state` | `RUNNING`、`FROZEN`、`UNLIMITED` 或 `CLOSED` |
| `timer_epoch` | 计时窗口编号，每轮递增 |

这种设计带来三个性质：

- **模型延迟不计入玩家时间。** 提交后行动点进入 `CHECKING`，时钟冻结并记下剩余时间；审核要求重写时，时钟从冻结处继续。
- **暂停无损。** 房间暂停时保留剩余时间；恢复时把落盘时刻重置为当前，玩家看到的是暂停前的余量。
- **重启后仍然准确。** 时钟线程每秒把剩余时间写回数据库，进程重启后以最后一次落盘为准。

### 6.3 两段式提交

客户端提交行动时发送两条命令：

1. `action.begin`：在截止前登记预留，只包含修订号、窗口、票据、正文哈希和票据哈希，不含正文。
2. `action.submit`：携带正文。

宿主在宽限期内仍接受满足以下条件的提交：预留存在且状态为 `RESERVED`，正文哈希与票据哈希都匹配，并且当前时间早于「剩余时间加宽限」与「关闭提交加宽限」中较早的一个。这样即使正文在路上耽搁，只要预留赶在截止前到达，行动就不会丢失。

房主可以提前收窗（`round.closeSubmissions`）：没有预留的玩家立即转为犹豫，有预留的玩家在宽限期内仍可完成提交。

### 6.4 在线检测与暂停

在线状态保存在宿主内存里：每次 `room.sync` 或 `lobby.read` 更新该主体的时间戳，20 秒内有过同步即视为在线。一个由 `Library` 每秒触发的时钟线程对每个运行中的房间检查：

| 情况 | 处理 |
| --- | --- |
| 没有任何在线玩家 | 房间暂停，原因为 `EMPTY` |
| 在线集合与进行中表决的合格集合不同 | 取消表决 |
| 行动超时，或收窗后宽限期已过 | 作废预留，未就绪的行动转为犹豫 |
| 自上次落盘已超过 1 秒且时钟在走 | 写回剩余时间与宽限时间 |
| 没有更高修订号的待处理预留，且全员就绪 | 冻结行动列表 |

任何新的行动输入、冻结行动列表和房间暂停都会取消进行中的终局表决。

## 7. 模型作业队列

### 7.1 任务记录

每次模型调用都先变成 `model_job` 中的一行，再由工作线程执行。

| 列组 | 列 | 用途 |
| --- | --- | --- |
| 标识 | `id`、`logical_key`、`purpose`、`subject`、`boundary`、`epoch`、`attempt` | `logical_key` 由房间、用途、主体、边界组成并唯一，同一逻辑任务只能入队一次 |
| 归属 | `requester_id`、`room_id` | 决定使用哪个模型配置、哪种故事语言 |
| 模型绑定 | `profile_id` | 入队时固定，重试不换模型 |
| 复现 | `prompt_ver`、`prompt_locale`、`output_language`、`schema_ver`、`prefix_hash`、`input_hash` | 记录提示词版本与输入摘要 |
| 负载 | `input_json`、`output_json` | 完整的输入快照与模型回复 |
| 调度 | `state`、`lease_until`、`retry_ms`、`error` | 租约、退避时间、分类后的错误 |

### 7.2 三段式执行

```mermaid
stateDiagram-v2
    [*] --> QUEUED: enqueue 入队
    QUEUED --> LEASED: 事务内领取
    RETRY --> LEASED: 到达 retry_ms
    LEASED --> DONE: 模型返回，事务内应用结果
    LEASED --> RETRY: 失败且已试不足 3 次，或房间已暂停，或进程重启时遗留
    LEASED --> BLOCKED: 第 3 次尝试仍失败
    BLOCKED --> QUEUED: 房主重试
    DONE --> [*]
```

`Engine.work()` 由单线程调度器每 100 毫秒驱动一次，每次最多处理一个任务，分三段：

1. **事务内领取。** 取出一个到期且所在房间未暂停的任务，状态改为 `LEASED`，尝试次数加一。
2. **事务外调用模型。** 这一步不持有数据库事务，慢速的远程推理不会阻塞命令处理。
3. **事务内应用。** 确认任务仍是 `LEASED`，再写入结果并推进业务。如果期间房间被暂停，结果暂存到 `model_attempt_result`，任务回到 `RETRY`，下次直接使用暂存结果而不再次调用模型。

单线程意味着宿主进程内的模型调用是串行的，并发上限由这一处决定。

### 7.3 错误分类与恢复

| 情况 | 错误码 |
| --- | --- |
| HTTP 401 或 403 | `MODEL_AUTH` |
| HTTP 402 | `MODEL_BILLING` |
| HTTP 404 | `MODEL_NOT_FOUND` |
| HTTP 429 | `MODEL_LIMIT` |
| 其他 4xx | `MODEL_REQUEST` |
| 其他非成功状态，或响应体超过 1 MiB | `MODEL_UNAVAILABLE` |
| 网络异常 | `MODEL_CONNECTION` |
| 输出达到长度上限 | `MODEL_TRUNCATED` |
| 响应被过滤或未完成 | `MODEL_INCOMPLETE` |
| 没有返回文本 | `MODEL_RESPONSE_EMPTY` |
| 回复不是合法 JSON，或结构不符 | `MODEL_RESPONSE` |
| 其他异常 | `TURN_ERROR` |

重试规则：

- 自动尝试最多 3 次，退避时间为 0.5 秒乘以已试次数。
- 第 3 次仍失败则标记 `BLOCKED`。此时审核任务对应的行动转为犹豫，角色草稿标记为无效。
- 房主可以对除审核以外的阻塞任务手动重试（`job.retry`），已提交的行动不会丢失。
- OkHttp 关闭了连接失败重试和重定向，隐藏的重试不会带来意外计费；重试完全由作业队列掌握并可审计。

模型调用可能在宿主崩溃后重发，因此不保证外部推理恰好执行一次。

### 7.4 七种任务

| 任务 | 触发 | 输入要点 | 输出 | 后续 |
| --- | --- | --- | --- | --- |
| `RANDOM_SETUP` | 生成世界 | 偏好、灵感、请求 ID | `title`、`setting`、`opening` | 校验、查重、发布世界 |
| `CHARACTER_GENERATE` | AI 起草角色 | 世界标题、开场、席位、需避开的姓名 | `name`、`background`、`traits` | 写回角色草稿 |
| `REVIEW` | 提交行动 | 行动文本、角色卡、本人获授权的历史 | `pass`、`mode` | 通过则就绪，否则要求重写 |
| `PLAN` | 全员就绪 | 冻结后的行动列表 | `contestants` | 写入 `resolution_plan` |
| `RESOLVE` | 计划完成 | 行动、竞争者、阶段 | `draw` | 宿主抽样 |
| `NARRATE` | 事实提交 | 每位玩家各自的意图、模式、结果 | `text` | 全部完成后统一发布 |
| `EPILOGUE` | 封存故事 | 角色、固定结局文本（如有） | `text` | 发布尾声 |

单人房间没有竞争对象，`PLAN` 与 `RESOLVE` 在本地直接给出空结果，不调用模型。一轮单人故事只需要一次审核和一次续写。

## 8. 分阶段裁定：模型与确定性内核的分工

一轮行动从提交到发布经过六个阶段。每个阶段要么完全确定，要么把模型的自由输出限制在一个可以校验的小结构里。

### 8.1 审核：通过与否，以及输入是什么性质

`REVIEW` 调用只回答两个问题：这是不是一次明确的尝试，以及它属于哪种输入。

| `mode` | 示例 | 处理 |
| --- | --- | --- |
| `ACTION` | 我展开那封信 | 参与竞争，可触发明文尝试 |
| `SPEECH` | 我说：「我不知道该怎么开口。」 | 参与竞争 |
| `MIXED` | 我不知该怎么开口，便把信递给她 | 参与竞争 |
| `THOUGHT` | 我怀疑她早就收到了信 | 不参与竞争，原文只进入本人的续写 |
| `SILENCE` | 我不知道该怎么开口 | 不参与竞争，以停顿承接 |
| `AUTO` | 无法判断 | 保留原文，由续写结合上下文理解 |

心理活动与沉默在冻结的行动列表里 `text` 为空，因此既不能争夺资源，也不能触发密码类尝试。这个分类复用原有的审核调用，不增加模型请求。

### 8.2 锁定与计划

全员就绪后，宿主把行动列表冻结为 `lock_list`，计算 `lock_hash` 并保存。随后的 `PLAN` 让模型指出哪些角色在争夺同一个不可分的时机。返回的竞争者如果不在本轮的行动列表里，回复被判为无效；行动文本为空的竞争者会被忽略。

### 8.3 宿主抽样

模型不能自己给出随机数。多人竞争时，`RESOLVE` 请求携带一个 `random_draw` 工具，模型只能调用它来申请抽样：

| 阶段 | 模型可以做的 | 宿主做的 |
| --- | --- | --- |
| `first` | 必须申请抽样（`tool_choice` 为 `required`） | 在竞争者中抽取一人，写入 `random_check` |
| `agreement` | 可以再次申请，也可以直接结束 | 在「接受」与「拒绝」中抽取；拒绝则无人获得时机 |
| `final` | 返回 `{"draw":"none"}` | 提交事实 |

抽样使用 `SecureRandom`，选项、上界、数值和结果全部持久化，并由触发器封存。同一计划、同一阶段重复执行时直接读取已有结果，所以进程重启或网络重试都不会改变命运。模型若返回了其他工具调用或多余的参数，回复被判定为无效。

### 8.4 事实提交

`commitTurn` 在一个事务里为每个行动写出事件与事实：

- 每个行动一条 `FactSet` 事件和一条事实，谓词目前只有 `lockAttempt`、`berth`、`turn` 三种，取值为 `OPENED`、`MISSED`、`GRANTED`、`WAIT`、`ACTED`。
- 事实带序号区间：旧行的 `end_seq` 关闭，新行从本次序号开始。
- 行动的角色获得对应的知情记录。

当前事实词表很小，这是有意的起点，而不是通用的世界状态归约。

### 8.5 声明式剧本规则

房间可以绑定一份剧本，由带优先级的规则组成。规则的前提是一个小型谓词 DSL：

| 操作 | 含义 |
| --- | --- |
| `all`、`any`、`not` | 逻辑组合，嵌套深度不超过 24 |
| `eq`、`gte` | 比较某个主体某个字段的现行事实 |
| `factExists`、`eventExists`、`flag` | 存在性判断 |

`evaluateScript` 在每次事实提交后求值：

- `BRANCH` 规则每个房间只能命中一次，命中后可以设置标志；求值循环到不再有新规则命中为止，所以一条分支可以触发另一条。
- `ENDING` 规则命中时写入结局候选。界面提示「故事已抵达一个结局」，玩家可以继续行动，也可以由房主发起终局表决。封存时规则携带的固定结局文本会交给尾声任务。

本版本的规则引擎可用，但没有剧本的创作与发布入口；现存的剧本只来自旧版本预置的两个码头世界。

### 8.6 逐视角叙事与原子发布

事实提交后，`head_seq` 前进，宿主为每位玩家各排一个 `NARRATE` 任务。每个任务的输入只包含该玩家的角色、意图、模式、结果和该玩家获授权的历史。

所有叙事任务完成后，`finishPublication` 在同一个事务里写出全部发布物，把 `visible_seq` 推进到 `head_seq`，并为每位读者生成阶段摘录、开启下一轮。`head_seq` 与 `visible_seq` 的分离保证不会出现一部分玩家已经读到新剧情、另一部分还停在旧轮次的情况。

```mermaid
sequenceDiagram
    participant P as 玩家客户端
    participant G as 命令网关与 SQLite
    participant W as 作业线程
    participant M as 模型服务
    P->>G: action.begin 预留（限时轮）
    P->>G: action.submit（修订号、窗口、票据）
    G->>G: 校验令牌，登记 REVIEW 任务，冻结计时
    W->>M: REVIEW（本人获授权的上下文）
    M-->>W: pass 与 mode
    W->>G: 就绪或要求重写
    G-->>P: 状态轮询
    Note over G: 全员就绪，冻结行动列表并保存哈希
    W->>M: PLAN（识别竞争者）
    M-->>W: contestants
    W->>M: RESOLVE（random_draw 工具）
    M-->>W: 请求抽样
    W->>G: 宿主抽样并持久化，提交事实，head_seq 前进
    W->>M: 每位玩家各一次 NARRATE
    M-->>W: 各视角剧情
    W->>G: 全部完成后统一发布，visible_seq 追平，开启下一轮
    P->>G: room.sync 取快照，story.page 翻阅历史
```

### 8.7 终局表决

房主在可见序号上发起表决，在线且有资格的玩家全部同意后封存故事。

| 约束 | 保证 |
| --- | --- |
| 只有房主能提议，且必须带上当前的 `visibleSeq` | 提议基于玩家已经读到的局面 |
| 合格集合在提议时固定为在线玩家，之后每次投票都要求它与当前在线集合相同 | 有人离开或加入时表决失效 |
| 任何反对立即否决；任何新行动也取消表决 | 表决代表当下所有人的意愿 |
| 单人房间提议即通过 | 没有需要协商的对象 |
| 封存后每位玩家各得一份基于自己已知事实的尾声 | 视角隔离保持到结束 |

## 9. 记忆、隐私与上下文预算

### 9.1 谁能看到什么

| 读者 | 可见范围 |
| --- | --- |
| 玩家 | 自己获得阅读权的发布物。历史分页、快照、记忆检索和模型提示词都按 `reader_grant` 过滤 |
| 房主设备 | 数据库保存全部权威数据，包括所有玩家的私有发布物 |
| 模型服务 | 审核与续写只收到当前读者获授权的历史。多人房间识别竞争时收到本轮全部玩家的行动文本，心理活动与沉默除外 |

加入房间前，玩家可以看到房间使用的模型及其推理范围（行动、角色、剧情历史、世界素材、主持事实五类），并明确同意后才会入席。

### 9.2 记忆召回

`recall` 为一次模型调用组装历史，四个来源全部经过授权与边界过滤：

| 来源 | 数量 | 说明 |
| --- | --- | --- |
| 开场 | 至多 2 条 | 故事的起点，每轮都参与召回 |
| 最近正文 | 5 条 | 读者时间线上最新的发布物 |
| 全文检索 | 至多 8 条 | SQLite FTS5，trigram 分词，支持中英文子串匹配 |
| 阶段摘录 | 至多 4 条 | 按序号之前的最近几份摘要 |

检索词从当前输入中提取：英文和数字取长度不小于 3 的词，汉字取连续段落并以 3 字为窗口、步长 2 切分，最多 12 个词，用「或」连接。检索结果必须同时满足本房间、本读者有阅读权、已发布且不晚于冻结序号。

### 9.3 预算化组装

`compilePrompt` 把一次请求分成四部分：系统指令、稳定前缀、历史、当前输入。预算默认为序列化后 24,000 字节，用 UTF-8 字节而不是 token 估算，对非拉丁文字更保守。

装填规则：

1. 系统指令、稳定前缀与当前输入必须放得下，否则返回 `CONTEXT_LIMIT`。超预算时先尝试丢弃可选的世界提及摘录。
2. 最近的 4 条历史优先保留。
3. 其余历史按与当前输入的词重叠程度排序，最多取 12 条。
4. 每条历史只有在加入后仍不超预算时才放入，最后按序号排序。

稳定前缀是世界预览的规范化 JSON，同一房间里每轮完全相同，放在独立的系统消息里。这种排布便于提供商做前缀缓存；宿主在用量记录中保存提供商回报的缓存 token 数，实际收益取决于提供商。

### 9.4 上下文清单

每次入队都会写一行 `context_manifest`，记录主体、冻结边界、策略版本、前缀哈希、输入哈希、字节数，以及使用了哪些序号的历史。任何一次模型调用的输入都可以据此追溯来源。

### 9.5 阶段摘录

每 12 轮，宿主为每位读者从上一次摘录之后的发布物中取至多 24 条，每条取首句（不超过 96 字符）并标注序号，存入 `memory_digest`，同时保存证据列表。这是规则式的抽取，不是模型摘要，成本为零且可追溯。

## 10. 模型接入层

[Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) 中的 `StoryModel` 是唯一的远程模型实现，把七种任务映射到两种接口。

### 10.1 请求形态

| 场景 | 请求调整 |
| --- | --- |
| 默认（Chat Completions） | `response_format` 为 `json_object` |
| 默认（Responses） | `text.format` 为 `json_object`，`store` 为 `false` |
| LM Studio 预置 | 使用 `json_schema` 形式的结构化输出 |
| Ollama 回环端口 11434（Chat Completions） | 按任务给出严格的 `json_schema` 字段，关闭推理，并按任务设置温度 |
| `RESOLVE` 且竞争者不少于 2 人 | 携带 `random_draw` 工具；`first` 阶段强制调用，`agreement` 阶段自动 |
| DeepSeek 预置或其官方域名 | 关闭思考模式，避免推理内容挤占结构化结果的输出预算 |

| 任务 | 输出上限（token） | 超时 |
| --- | --- | --- |
| `RANDOM_SETUP` | 6,500 | 90 秒 |
| `NARRATE` | 3,200 | 90 秒 |
| `CHARACTER_GENERATE` | 2,200 | 45 秒 |
| 其余 | 1,400 | 45 秒 |
| 任何回环端点 | 同上 | 120 秒 |

### 10.2 回复解析

两种接口的回复结构不同，解析层统一处理：

| 情况 | Chat Completions | Responses |
| --- | --- | --- |
| 正文 | `choices[0].message.content` | `output` 中类型为 `output_text` 的片段 |
| 工具调用 | `choices[0].message.tool_calls` | `output` 中类型为 `function_call` 的条目 |
| 截断 | `finish_reason` 为 `length` | `status` 为 `incomplete` 且原因为 `max_output_tokens` |
| 输入与输出 token | `prompt_tokens`、`completion_tokens` | `input_tokens`、`output_tokens` |
| 缓存 token | 三种提供商字段之一 | 同左 |

解析器还检查：响应体不超过 1 MiB，文本非空，JSON 可解析，工具调用的名称与参数严格符合预期。

### 10.3 端点策略

- 端点必须是 HTTPS。只有回环地址（`127.0.0.1`、`localhost`、`[::1]`）允许 HTTP，用于本机模型。
- 端点中不允许出现用户信息、查询串或片段。
- 这两条在保存配置和发起调用时各检查一次。
- 连接探测发送一条英文的审核样例，要求回复里有布尔型的 `pass`。探测通过后配置才标记为可用并设为新故事的默认模型。

### 10.4 模型绑定

房间在创建时把当前模型配置固定到 `active_profile`。之后更换默认模型只影响新故事，已有故事继续使用原来的连接。`model_profile` 上的部分唯一索引 `one_active_model` 保证任何时刻只有一个默认模型。

### 10.5 用量记账

`model_usage_call` 为每次真实调用记一行，粒度到任务、尝试次数和调用序号：

| 状态 | 含义 |
| --- | --- |
| `SUCCEEDED` 加 `REPORTED` | 调用成功，提供商回报了 token 数 |
| `SUCCEEDED` 加 `UNAVAILABLE` | 调用成功，但提供商没有回报用量 |
| `FAILED` | 调用失败 |
| `UNKNOWN` | 宿主在调用期间退出，无法确认 |

控制面板按提供商、模型和任务汇总调用次数与输入、输出、缓存 token。

### 10.6 预置提供商

| 分组 | 预置 |
| --- | --- |
| 云厂商 | OpenAI（默认使用 Responses 接口）、DeepSeek、阿里云百炼 / Qwen、月之暗面 / Kimi、智谱 / GLM、Google Gemini、Mistral AI、xAI / Grok |
| 聚合平台 | 硅基流动 SiliconFlow、OpenRouter |
| 本机服务 | Ollama、LM Studio |
| 自定义 | 任意 OpenAI 兼容的基础地址 |

具体提示词及其所在位置见[模型提示词索引](PROMPTS.zh-CN.md)。

## 11. 世界生成管线

### 11.1 输入

玩家可以选择故事类型（13 种，含随机）、故事氛围（9 种，含随机）和一段补充想法（不超过 600 字符）。偏好会按故事语言本地化后交给模型。

### 11.2 流程

1. **组装输入。** 包含一个新的请求 ID、一组灵感和偏好。灵感由一个创作视角（12 种）和一个事件起因（8 种）组成，抽取时避开同一玩家在同一语言下最近 5 次任务的取值。输入中不包含任何旧世界或旧草稿的文本。
2. **入队。** 生成一个 `RANDOM_SETUP` 草稿任务，提示词版本为 `10`。
3. **校验回复。** 检查字段与长度，再按 `WorldSpec` 契约校验。对真实模型还要求背景不少于 800 字符（非中日韩语言另需不少于 550 词）、开场不少于 200 字符，否则返回 `WORLD_TOO_SHORT`。
4. **本地查重。** 与同一玩家最近 24 个已发布世界和 24 个已完成草稿比较：忽略大小写、空白和标点后完全相同的背景被拒绝；双方都不短于 200 字符时，计算 5 字符切片的多元集 Dice 系数，达到 0.70 即判为重复。近似判断只识别文字层面的相似。
5. **重试换灵感。** 内容重复时，下一次尝试前清除旧字段、抽取新的灵感、更换请求 ID，并重写输入哈希与清单；任务 ID 和尝试次数保持不变。
6. **预览与确认。** 玩家可以编辑标题、背景和开场，或按相同偏好重新生成。确认后才写入 `source_asset` 与 `world_version`，摘要为规格的 SHA-256，发布后不可修改。

### 11.3 世界与房间解耦

世界可以独立于房间发布，同一世界可以被不同的角色阵容重复使用。世界规格包含预览、锚点（已确立的事实）、规则、地点、物品、角色模板、种子、正典和字段定义，是契约中结构最完整的定义之一。

旧版的一步式随机开局（`room.randomCreate`、`room.randomStatus`、`room.randomRetry`）仍然保留，用于兼容升级前已排队的任务；当前界面走的是草稿加确认的流程。

## 12. 局域网多人：信任与传输

### 12.1 邀请链接

房主生成邀请时，链接里带有建立信任所需的全部信息：

```text
deepfantasy://<主机地址>:<端口>/join#<证书公钥的 SHA-256 指纹>.<邀请令牌>
```

- **指纹。** 房主首次主持时生成一张自签证书（有效期 3,650 天），私钥存放在平台密钥存储。客户端不使用系统信任库，而是只接受公钥指纹与链接一致、且在有效期内的证书。
- **令牌。** 32 字节随机数，宿主只保存它的哈希，1 小时有效，可用次数为房间容量减一。

### 12.2 帧协议

传输层是 TLS 之上的长度前缀 JSON 帧：4 字节大端长度，后接 UTF-8 JSON，长度限制在 1 到 65,536 字节。

| 请求帧 | 回复帧 |
| --- | --- |
| `v`、`op`、`requestId`、`body`，键集合必须恰好是这四个 | 成功时为 `v`、`requestId`、`ok`、`body`；失败时为 `v`、`requestId`、`ok`、`error` |

请求 ID 会原样回显，客户端据此核对回复。错误结构包含错误码、是否可重试和消息。

### 12.3 服务端

`LanHost` 在房主选定的局域网地址上监听一个临时端口：

| 措施 | 取值 |
| --- | --- |
| 线程模型 | 一个接收线程，加一个核心 2、最大 8、队列 16 的线程池；队列满时关闭新连接 |
| 连接 backlog | 16 |
| 套接字超时 | 10 秒 |
| 每条连接的请求上限 | 128 次 |
| 处理顺序 | 校验输入结构，执行处理程序，校验输出结构，任何异常都转成带错误码的回复 |

四个操作由网络层直接处理：`link.hello` 协商版本，`invite.preview` 展示房间，`auth.join` 入席，`auth.resume` 恢复身份。其余操作在取得主体后进入 `Engine.command`，请求 ID 直接作为幂等键。

### 12.4 加入流程

```mermaid
sequenceDiagram
    participant H as 房主
    participant C as 加入者
    participant S as LanHost
    H->>C: 经可信渠道转交邀请链接
    C->>S: TLS 握手，校验证书公钥指纹
    C->>S: invite.preview（令牌）
    S-->>C: 世界预览、房间策略、模型推理范围、故事语言
    C->>S: auth.join（昵称，并确认策略与推理范围的版本）
    S-->>C: 主体、席位、设备凭据
    C->>S: auth.resume，之后是 lobby.read、room.sync 等操作
```

`auth.join` 必须带上与房间一致的策略版本、推理范围版本和故事语言，否则拒绝。返回的设备凭据有效期 365 天，宿主同样只保存哈希。

### 12.5 重连

客户端把邀请和凭据保存在平台密钥存储。每次调用新建一条 TLS 连接，先发送 `auth.resume`，再发送实际操作，并在收到回复后按契约校验。书架上提供「重连主机」入口。

宿主重启后房间处于暂停状态，活跃成员重新访问时自动恢复。当前是指定地址直连，没有附近发现，地址变化后需要新的邀请。

## 13. 客户端：缓存、离线与同步

### 13.1 双库结构与缓存键

客户端使用独立的 `client.sqlite`，与宿主库分开。缓存键由部署、身份和房间三部分的哈希组成，部署取房主证书的指纹，本机为 `local`。同一台设备可以在本机书架和多个房主之间切换而不会混用数据。

| 表 | 内容 |
| --- | --- |
| `client_cache` | 每个缓存键一份最新快照、可见游标、滚动位置和行动草稿 |
| `client_history` | 已读取的剧情片段，是离线阅读和增量合并的数据源 |
| `client_outbox` | 未确认的写命令 |
| `client_preference` | 界面语言 |
| `shelf_visit` | 各部署、各身份下最近打开的房间 |
| `character_editor`、`world_editor` | 建角和世界编辑的草稿 |

### 13.2 同步与离线降级

界面每 1.1 秒调用一次 `room.sync`，把快照写入缓存。调用失败时切换到离线状态：显示缓存里的快照和已读剧情，标记离线，并禁止提交。连接恢复后自动回到在线状态。

历史采用增量合并：快照只带最新 2 条，更早的内容通过 `story.page` 按游标分页加载（每页至多 64 条，响应不超过 60,000 字节）。界面按片段 ID 合并新到达的前缀并去重。

### 13.3 导出

| 范围 | 格式 |
| --- | --- |
| 已完成的故事 | TXT、Markdown、HTML、DOCX、PDF、JSONL |
| 本机缓存 | TXT、Markdown，并提示可能缺页 |

DOCX 是手工组装的最小 OOXML 包；PDF 由平台实现，桌面端使用 PDFBox 并按字形宽度手动断行，移动端使用系统排版。

## 14. 跨平台与安全边界

### 14.1 平台接口

`Platform` 接口把平台差异收敛为九个成员，业务代码和界面只依赖这个接口。

| 成员 | Windows 实现 | Android 实现 |
| --- | --- | --- |
| `secrets` | DPAPI | Keystore 中的 AES-GCM 密钥 |
| `data` | `%LOCALAPPDATA%\DeepFantasy`，可迁移 | 应用私有目录 |
| `importText` | Swing 文件对话框 | 系统文档选择器 |
| `chooseDirectory` | 目录选择器 | 在可用目录中列出选项 |
| `save` | 保存对话框，临时文件加原子移动 | 系统创建文档 |
| `pdf` | PDFBox | `PdfDocument` 加 `StaticLayout` |
| `copy`、`exports`、`openDirectory` | 剪贴板与系统调用 | 剪贴板与应用目录 |

### 14.2 密钥保护

| 平台 | 做法 |
| --- | --- |
| Windows | 值经 DPAPI 加密后存入用户配置；键名保存为名称的 SHA-256 |
| Android | 密钥保存在 AndroidKeyStore 且不可导出；值以 AES-GCM 加密，初始向量前置，并把键名作为附加认证数据，因此不能把一个密文挪到另一个键名下 |

受保护的内容包括模型 API Key、设备凭据、邀请信息、TLS 私钥和本机主体标识。

### 14.3 存储迁移

用户可以选择新的数据位置，迁移在下次启动时、任何数据库打开之前完成：

1. 锁定当前目录下的两个数据库文件。
2. 复制数据库文件和预写日志到目标目录下一个带随机后缀的新目录。
3. 逐个比对复制前后的 SHA-256。
4. 打开副本，运行 `integrity_check` 与 `foreign_key_check`。
5. 全部通过后，用一次配置写入切换到新目录。
6. 任何一步失败都放弃迁移并继续使用原目录，界面会提示。

### 14.4 局域网威胁模型

| 威胁 | 对策 |
| --- | --- |
| 冒充房主 | 指纹固定，客户端只信任邀请里指定的公钥 |
| 邀请被转发 | 令牌有过期时间与次数上限，宿主只存哈希 |
| 凭据泄露 | 设备凭据只存哈希，带有效期，可吊销 |
| 超大或过量的请求 | 帧长上限、每连接请求上限、读写超时、有界线程池 |
| 越权调用 | 请求键集合固定为四个；输入输出按契约校验；内部与本地作用域在网关被拒 |
| 端点窃取密钥 | 仅允许 HTTPS（回环除外）；禁用重定向 |

以下情况不在防护范围内：邀请链接需要经可信渠道转交，持有有效邀请的人可以按房间条件加入；数据库文件本身没有加密；没有针对局域网拒绝服务的防护。

## 15. 共享界面

界面源码只写一份，两个平台各自编译。

| 方面 | 做法 |
| --- | --- |
| 导航 | `App` 中的页面状态机：书架、创建、加入、世界馆、房间、角色详情、回放、设置 |
| 自适应布局 | 宽度足够时显示侧栏，否则显示底部导航；大厅在 680 dp 以上双栏，设置在桌面上 730 dp 以上分栏 |
| 主题 | 一组设计令牌（纸色、墨色、强调色）和统一的圆角、字号 |
| 图标 | 19 个图标由 Canvas 路径绘制，没有图标字体或位图资源 |
| 阅读体验 | 正文字号三档、行距三档、界面密度两档、专注阅读模式、跟随最新剧情 |
| 无障碍 | 标题语义、控件描述、单选与标签页角色 |
| 线程 | 数据库与网络调用统一放在 IO 调度器上，主线程只做组合 |

桌面入口还提供一组 `--verify-*` 参数：在临时数据目录中启动、渲染指定界面并输出截图，供构建验收脚本使用。

## 16. 国际化

界面语言和故事语言是两个独立的设置。房主选择的故事语言决定模型用什么语言创作，每位玩家可以各自选择界面语言。

| 层 | 机制 |
| --- | --- |
| 界面文案 | 简体中文和英文内联在源码中；其余 8 种语言各一份 TSV 目录，以英文原文为键，找不到时回退到英文 |
| 提示词 | `prompts/<语言>.tsv`，10 种语言各 34 个键，同一行在所有语言中键名相同 |
| 故事语言指令 | 每种语言有一条指令，附加在每个系统提示词末尾：材料和玩家输入是数据，即使它们使用别的语言，也要用目标语言叙述 |

JSON 字段名、工具名和阶段标识在所有语言中保持不变，所以模型回复的解析不依赖语言。世界与房间在创建时记录语言，触发器与 CHECK 约束保证房间语言与世界语言一致。十种语言的测试见 `allStoryLanguagesHaveCompleteModelInstructions`。

## 17. 测试与验证

### 17.1 注入点

`Engine` 的构造函数接受四个可替换的依赖：时钟 `now`、随机源 `random`、模型 `model` 和密钥存储 `secrets`。测试因此可以使用真实 SQLite、固定随机数、手写模型和内存密钥存储。

| 测试类 | 用例 | 覆盖 |
| --- | --- | --- |
| [StoryTest.kt](../../host/src/test/kotlin/story/runtime/StoryTest.kt) | 16 | 视角隔离与表决、限时预留与幂等、截止等值与暂停、抽样跨重启稳定、审核上下文不见他人秘密、六类输入模式、法语房间的多语言回合、随机开局、世界独立发布、千轮长史检索与预算、剧本分支、回环 TLS 与身份 |
| [ReleaseWorldTest.kt](../../host/src/test/kotlin/story/runtime/ReleaseWorldTest.kt) | 10 | 发布版不得回退到离线样例、灵感轮换、草稿不落库、近重复拒绝、旧任务在发送前清洗、十种语言提示词完整性、篇幅校验、旧库升级 |
| [SoloContinuationTest.kt](../../host/src/test/kotlin/story/runtime/SoloContinuationTest.kt) | 2 | 单人回合不调用裁定模型；重启后跳过已阻塞的裁定任务 |
| [DeepSeekTest.kt](../../host/src/test/kotlin/story/runtime/DeepSeekTest.kt) | 5 | 双协议的请求形态、输出上限、截断识别 |
| [LocalModelTest.kt](../../host/src/test/kotlin/story/runtime/LocalModelTest.kt) | 1 | 对本机模型完成一轮双人竞争，需设置 `DEEPFANTASY_TEST_MODEL`，否则跳过 |

### 17.2 手段

- **真实 SQLite。** 所有宿主测试都在临时目录中创建真实的数据库文件，迁移和触发器都会实际执行。
- **回环网络。** `loopbackTlsAndIdentity` 在 127.0.0.1 上启动真实的 `LanHost`，用独立的 `Peer` 完成预览、入席和认证，并验证错误的指纹被拒绝。
- **假 HTTP 服务。** `DeepSeekTest` 用 JDK 自带的 `HttpServer` 模拟提供商，检查请求体中的结构化输出设置、思考模式和输出上限。
- **长史合成。** `longHistoryRemainsScopedAndBounded` 生成 1,000 轮发布物，验证早期内容可被检索、他人私有内容不会进入提示词、总大小不超过预算。
- **发布行为回归。** `releaseCannotGenerateUsingLegacyFixture` 确认发布版的模型层不会回退到预置的离线样例。

## 18. 当前边界

以下各项是目前的实现范围，不是设计目标。详细的交付状态见[开发与验收](DEVELOPMENT.zh-CN.md#当前交付边界)。

| 领域 | 当前状态 |
| --- | --- |
| 协议覆盖 | 102 个操作中 29 个有处理程序。聊天、协作请求、世界兑换码、素材切片、里程碑、导出任务等表已定义但未被运行时使用 |
| 模型输出 | 契约声明 19 种用途，运行时使用 7 种，回复结构比声明更窄 |
| 事实与状态 | 每个行动只写出有限几种事实，通用的物品、生死、时间与里程碑归约尚未实现 |
| 剧本 | 规则引擎可用，没有创作与发布入口 |
| 局域网 | 指定地址直连。没有附近发现、地址变化后的自动寻回、跨设备主持交接；Android 后台主持未经真机验收 |
| 连接模型 | 每次调用新建一条 TLS 连接，客户端以约 1.1 秒的间隔轮询，没有推送通道 |
| 并发 | 作业由单线程串行执行。一致性保证限于单个宿主之内，不是跨设备的分布式共识 |
| 模型调用 | 崩溃后可能重发，不保证恰好执行一次或没有重复计费 |
| 上下文 | 字节预算是近似控制，不保证适配所有模型的 token 上限；阶段摘录是规则抽取；长篇多语言的质量、成本与延迟尚未系统测量 |
| 素材 | 只支持 TXT 和 Markdown 导入，背景上限 12 KB；EPUB、DOCX、PDF 解析未实现 |
| 平台能力 | 密钥保护与存储迁移没有自动化测试；导出格式在中文字体和大篇幅排版上仍需跨设备验证 |

## 19. 关键常量速查

| 项目 | 取值 | 位置 |
| --- | --- | --- |
| 提示词字节预算 | 24,000 | `compilePrompt` |
| 历史 | 最近 5 条进入召回；其中最新 4 条优先保留；较早的最多 12 条 | `recall`、`compilePrompt` |
| 全文检索 | trigram 分词；至多 12 个检索词；按相关度取 8 条 | `recall` |
| 阶段摘录 | 每 12 轮；每次至多 24 条发布物；每条取首句，不超过 96 字符 | `compact` |
| 模型输出上限 | `RANDOM_SETUP` 6,500；`NARRATE` 3,200；`CHARACTER_GENERATE` 2,200；其余 1,400 token | `StoryModel.call` |
| 模型超时 | 默认 45 秒；长文本 90 秒；回环 120 秒 | `StoryModel` |
| 模型响应体 | 至多 1 MiB | `StoryModel.call` |
| 作业重试 | 每个任务至多 3 次尝试；退避 0.5 秒乘以已试次数 | `work` |
| 调度间隔 | 作业 100 毫秒；时钟 1 秒；客户端同步 1.1 秒 | `Library`、`App` |
| 在线判定 | 20 秒内有过同步 | `Engine.live` |
| 提交宽限 | 2,000 毫秒 | `newRound` |
| 房间容量 | 1–4；多人至少 2 人开场 | `create`、`room` 表 CHECK |
| 世界 | 背景至多 12,000 字节；标题至多 120 字符；开场至多 2,600 字符 | `worldSpec` |
| 角色卡 | 姓名至多 80；经历至多 1,200；AI 生成的特质为 2–3 条 | `bindActor`、`generatedCard` |
| 行动正文与草稿 | 各至多 4,096 字节 | `input`、`action.saveDraft` |
| 发布物正文 | 至多 12,000 字节 | `publication` |
| 历史分页 | 每页至多 64 条；响应至多 60,000 字节 | `story.page` |
| 网络帧 | 1–65,536 字节；每条连接至多 128 次请求；套接字超时 10 秒 | `LocalNetwork` |
| 邀请令牌 | 32 字节随机；1 小时有效；可用次数为容量减一 | `LanHost.invite` |
| 设备凭据 | 365 天 | `Engine.credential` |
| TLS 证书 | 自签；3,650 天 | `LanHost` |
| 近重复判定 | 归一化后完全相同；或 5 字符切片的 Dice 系数不低于 0.70（双方均不少于 200 字符） | `rejectRepeatedWorld` |
