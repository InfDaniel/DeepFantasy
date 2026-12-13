# DeepFantasy 开发与验收

**简体中文** · [English](../en/DEVELOPMENT.en.md)

[技术架构与实现](ARCHITECTURE.zh-CN.md) · [模型提示词索引](PROMPTS.zh-CN.md)

本页为开发范围说明。安装和新版本行为以 [主 README](../../README.md) 为准。正式应用已取消离线 AI 样例，模拟模型仅用于测试。

可直接下载 [Windows 安装包](../../dist/DeepFantasy-0.0.1.msi?raw=true)或 [Android 测试版](../../dist/DeepFantasy-0.0.1-debug.apk?raw=true)，并对照 [SHA-256 清单](../../dist/SHA256SUMS.txt)校验文件。

## 构建

Windows 构建机需要 JDK 21。Android 还需 Android SDK Platform 35、Build Tools 35.0.0 及已接受的 SDK 许可。本仓库附 Gradle 8.13 wrapper。构建使用 Kotlin 2.2.20、Compose Multiplatform 1.9.1、AGP 8.9.2 和 AndroidX Bundled SQLite 2.5.2，依赖锁文件随源码交付。

```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
```

脚本运行主机测试、生成 Windows 可运行目录与 MSI、构建 Android debug 和 release，并把安装包和 SHA-256 清单汇集到 `dist`。本机准备好的工具在 `.tools` 中，不参与源码发布。其他机器可设置 `JAVA_HOME` 和 `ANDROID_HOME`，首次构建需要访问依赖源。独立运行桌面开发版可执行 `.\gradlew.bat :desktopApp:run`。

Android debug APK 使用构建机的调试证书，适合内部试装。默认 release APK 为未签名产物。生成正式签名包时，由发布者在当前进程提供已有密钥库对应的 `DEEPFANTASY_KEYSTORE`、`DEEPFANTASY_STORE_PASSWORD`、`DEEPFANTASY_KEY_ALIAS`、`DEEPFANTASY_KEY_PASSWORD`。发布凭据由发布者保管。Windows MSI 当前未作 Authenticode 签名。

`dist` 只收录可直接安装的文件。未签名的 Android release 包保留在 `androidApp/build/outputs/apk/release/`。发布新版本时，请同步更新各语言 README 和开发文档中的下载链接以及 `.gitignore` 的例外规则，将对应的安装包与校验文件一起提交。

## 验证

```powershell
.\gradlew.bat :host:test
.\build.ps1 -LocalTestModel 'qwen3:1.7b'
.\verify-build.ps1 -LaunchDesktop
```

常规测试使用真实 SQLite、可控时钟、固定抽样和临时数据目录。TLS 集成用例在回环地址启动真实主机、校验主机公钥指纹并让独立客户端入房。可选模型测试使用 `http://127.0.0.1:11434/v1`，仅发送原创测试剧情，验证两位玩家提交、命运抽样、模型用量与下一轮的发布。JUnit XML 位于 `host/build/test-results/test`。

## 源码位置

| 工程 | 职责 |
|---|---|
| contracts | 固定协议、JSON Schema 校验、主机和客户端 SQL 迁移 |
| domain | 世界与角色、十种语言的创作提示与界面资源、带预算的上下文组装 |
| host | SQLite 单写事务、模型队列、可见性、轮次、固定分支、投票、TLS 主机 |
| client | 按身份隔离的缓存、命令发件箱、存储迁移、文档导出、共用 Compose 界面 |
| desktopApp | Windows 入口、DPAPI、系统文件选择、PDF 字体和安装包 |
| androidApp | Android 入口、Keystore、文档选择器和 PDF 输出 |

## 当前交付边界

此版本提供可安装的核心故事链路。正式协议文件列有 102 个操作，其中 29 个已有处理程序，详见[技术架构与实现 3.4](ARCHITECTURE.zh-CN.md#34-契约与实现的对应)；接入情况应以实际处理程序与集成测试为准。以下项目仍影响完整产品验收。

- 局域网目前使用邀请链接和指定地址直连。附近服务发现、无路由器热点、Android 前台主持与后台保活、换地址自动寻回、Windows 与 Android 轮流主持四台真机的验收仍待完成。
- 多人核心覆盖开场、私有视角、全房行动、分阶段抽样和终局表决。中途入场审批、退役与管理交接、AI 代行、公共屏和聊天协作仍需完整实现。
- 剧情结算当前支持样例的密码、竞争、有限事实写入与固定剧本分支。开放世界的通用物品、生死、时间与里程碑归约、长线状态栏更新、自然收束和无行动机会快进尚未覆盖全部规则。
- 现有长篇上下文按读者授权和断面读取，使用全文检索、近期正文和有来源的阶段摘录。多语言千轮真实模型质量、缓存收益、长期成本及延迟均需进一步测量。
- 世界自写、短文本导入与个人视角导出已接入。长篇小说的 EPUB、DOCX、PDF 素材解析、作者剧本发布、跨部署世界包与完整恢复包仍待实现。导出格式还需跨设备验证中文字体和大篇幅排版。
