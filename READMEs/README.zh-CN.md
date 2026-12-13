<p align="center"><img src="../docs/assets/icon.png" width="80" alt="DeepFantasy" /></p>
<h1 align="center">DeepFantasy</h1>
<p align="center"><strong>构建一个世界，成为其中的人物，让选择推动故事。</strong><br />面向 Windows 与 Android 的 AI 互动故事创作空间。</p>

<p align="center"><a href="../README.md">English</a> · 简体中文 · <a href="README.zh-TW.md">繁體中文</a> · <a href="README.ja-JP.md">日本語</a> · <a href="README.ko-KR.md">한국어</a> · <a href="README.es-ES.md">Español</a> · <a href="README.tr-TR.md">Türkçe</a> · <a href="README.ru-RU.md">Русский</a> · <a href="README.fr-FR.md">Français</a> · <a href="README.de-DE.md">Deutsch</a></p>

<p align="center">DeepFantasy 把世界构建、角色创建和互动游玩放在同一个本地工作空间。故事可以是日常生活、历史冒险、未来幻想，也可以来自你自己的设想。世界由大家共用，每位玩家独立创建角色，从自己的视角行动。</p>

<p align="center"><strong>0.0.1 · Windows x64 · Android 12 及以上 · 十种界面与故事语言</strong></p>

<p align="center"><strong><a href="../dist/DeepFantasy-0.0.1.msi?raw=true">下载 Windows 安装包（MSI）</a> · <a href="../dist/DeepFantasy-0.0.1-debug.apk?raw=true">下载 Android 测试版（APK）</a></strong> · <a href="../dist/SHA256SUMS.txt">SHA-256</a></p>

<p align="center"><img src="../docs/assets/create.png" alt="创建故事界面" width="800" /></p>

## 主要功能

- **四种世界来源**：AI 随机创作、上传 TXT/Markdown、自写背景、使用已保存的世界，都在创建故事的开始界面。
- **有来龙去脉的世界**：生成生活背景、历史、规则与代价、群体关系和可以采取行动的开场。每次创作都会重新抽取灵感，近期世界和草稿只在本地用于查重。
- **世界与角色分开创建**：玩家可以自己编写，也可以用 AI 随机生成姓名、经历、在场缘由和性格，修改后确认。同一个世界可以搭配不同角色多次开局。
- **单人及局域网多人**：最多四人共享世界，各自获得可见的剧情；所有已入席玩家确认角色后由房主开场。
- **适合连续阅读**：滚动查看前文、加载更早的剧情、专注阅读，以及字号、行距、界面密度设置。
- **模型与数据可控**：连接兼容的云端服务、聚合网关或本机模型，验证连接、查看已记录用量，并管理本地世界与存档。
- **回放与导出**：终局后可导出本人有权阅读的 TXT、Markdown、HTML、DOCX、PDF、JSONL；离线缓存可导出 TXT/Markdown。

## 安装与开局

1. 从上方下载适合设备的安装包，对照 SHA-256 清单核对文件。Windows 用户双击 MSI，Android 用户在手机上打开测试版 APK，按系统提示安装。
2. 打开「控制面板 → 模型连接」，选择提供商，核对 API 类型、基础地址与模型 ID，填写需要的 API Key，然后验证。验证会发送一条测试输入。模型需要支持 JSON 输出，多人竞争判定还使用工具调用。
3. 点击「创建故事」，选择故事语言、世界来源、人数和可选的行动时限。
4. 在准备页阅读共同背景，填写角色或点击「AI 随机生成角色」，修改草稿并确认。多人时复制邀请给同一局域网内的朋友，所有已入席玩家准备好后由房主开始。
5. 提交角色打算尝试的行动，或选择「犹豫一瞬」让场景继续发展。以后可从书架继续。

**AI 创作和续写需要连接模型。发布包不再包含离线 AI 回复生成器。** 首次打开时会显示四步操作引导，也可以从「控制面板 → 常规 → 使用帮助」重新打开。AI 随机创作可单选故事类型和氛围，两项都默认随机。生成后可以编辑标题、背景和开场，也可以按相同偏好重新生成。

## 世界生成与提示词

世界可在创建故事时使用，也可在「世界馆」独立生成、保存、归档和复用。TXT/Markdown 使用系统文件选择器，导入后先检查正文并填写标题。当前背景上限为 UTF-8 编码的 12 KB，暂不解析 PDF、EPUB 或长篇小说。

中文背景要求约 1000–1600 字，至少 800 字，覆盖时代、地理、日常生活、规则、群体诉求、历史变化与可到达地点；另写约 300–500 字的开场。英文等按词分隔的语言要求约 700–1000 词并校验最低篇幅，日语和韩语采用字数目标。生成失败会显示错误，不会回退到预写文本。实际文学质量仍取决于所用模型。

| 用途 | 具体位置 |
| --- | --- |
| 世界提示词、随机维度与校验 | [RandomStories.kt](../domain/src/main/kotlin/story/domain/RandomStories.kt) |
| 多语言世界、角色和续写提示词 | [prompts](../domain/src/main/resources/prompts) |
| 角色提示词与请求组装 | [Stories.kt](../domain/src/main/kotlin/story/domain/Stories.kt) |
| 续写要求 | [多语言提示词](../domain/src/main/resources/prompts)中的 `NARRATE` |
| 独立请求标记、近期世界避重 | [WorldGeneration.kt](../host/src/main/kotlin/story/runtime/WorldGeneration.kt) |
| 界面翻译 | [i18n](../domain/src/main/resources/i18n) |

## 多语言

支持简体中文、英语、繁体中文、日语、韩语、西班牙语、土耳其语、俄语、法语和德语，本版不加入越南语。界面语言和故事语言分别设置；切换界面不会重写已有世界或存档。专有名词、提供商名称和导入原文保留原样。欢迎母语使用者参与[翻译校订](../CONTRIBUTING.md#translations)。

## 模型、存档与升级

云端配置会把世界素材、角色、当前行动、获准读取的历史和主持信息发送给所选提供商。局域网玩家加入前会看到模型处理范围。Windows 凭据通过 DPAPI 保存，Android 使用 Keystore。修改默认模型只影响新故事，已有故事保留创建时的连接。

更换版本前请关闭应用并保留数据目录。公开版 0.0.1 的 Windows 安装包版本号低于内部测试版 0.1.x，已安装 0.1.x 时可能需要先卸载旧程序，再安装 0.0.1。卸载时请保留数据目录。语言升级会迁移现有数据。旧版离线样例故事可以继续阅读，但不再获得样例续写。连接模型后，可使用保存的世界重新开局。

## 构建与验证

需要 JDK 21；Android 还需要 SDK Platform 35、Build Tools 35.0.0 和已接受的许可；Windows MSI 打包需要 PATH 中的 WiX 3。工程使用 Gradle 8.13、Kotlin 2.2.20、Compose Multiplatform 1.9.1。

```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
.\verify-build.ps1 -LaunchDesktop
```

脚本优先使用 `.tools` 中已准备的工具；其他机器设置 `JAVA_HOME`、`ANDROID_HOME` 和 WiX，首次解析依赖需要联网。开发运行使用 `gradlew.bat :desktopApp:run`，主机回归测试使用 `gradlew.bat :host:test`。模拟模型只存在于测试源码。

Android debug APK 供试装。正式签名需要发布者提供 `DEEPFANTASY_KEYSTORE`、`DEEPFANTASY_STORE_PASSWORD`、`DEEPFANTASY_KEY_ALIAS`、`DEEPFANTASY_KEY_PASSWORD`；否则 release APK 未签名。Windows MSI 当前未作 Authenticode 签名。

## 工程与当前边界

`contracts` 管理协议与数据库定义，`domain` 管理世界、角色和提示词，`host` 管理队列、轮次、可见性和局域网，`client` 管理缓存与共用界面，`desktopApp` / `androidApp` 负责平台集成。

应用仍在持续开发。局域网自动发现、Android 后台主持、跨设备主持交接、中途加入、AI 代行、通用物品与生死状态推演、完整恢复包仍需完善；长篇、多语言模型质量及混合设备多人游玩还需扩大验证。详见[技术架构与实现](../docs/zh-CN/ARCHITECTURE.zh-CN.md)、[开发与验收范围](../docs/zh-CN/DEVELOPMENT.zh-CN.md)、[版本记录](../CHANGELOG.md)和[贡献指南](../CONTRIBUTING.md)。

目前的已知问题涉及行动审核失败后的恢复、暂停任务重试、多人对话、限时提交、终局和长上下文。在特定条件下行动可能丢失或故事可能卡住。持续游玩前请参阅[已知问题](../docs/KNOWN_ISSUES.md)。
