<p align="center"><img src="../docs/assets/icon.png" width="80" alt="DeepFantasy" /></p>
<h1 align="center">DeepFantasy</h1>
<p align="center"><strong>構建一個世界，成為其中的人物，讓選擇推動故事。</strong><br />面向 Windows 與 Android 的 AI 互動故事創作空間。</p>

<p align="center"><a href="../README.md">English</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文</a> · <a href="README.ja-JP.md">日本語</a> · <a href="README.ko-KR.md">한국어</a> · <a href="README.es-ES.md">Español</a> · <a href="README.tr-TR.md">Türkçe</a> · <a href="README.ru-RU.md">Русский</a> · <a href="README.fr-FR.md">Français</a> · <a href="README.de-DE.md">Deutsch</a></p>

<p align="center">DeepFantasy 把世界構建、角色創建和互動游玩放在同一個本地工作空間。故事可以是日常生活、歷史冒險、未來幻想，也可以來自你自己的設想。世界由大家共用，每位玩家獨立創建角色，從自己的視角行動。</p>

<p align="center"><strong>0.0.1 · Windows x64 · Android 12 及以上 · 十種界面與故事語言</strong></p>

<p align="center"><strong><a href="../dist/DeepFantasy-0.0.1.msi?raw=true">下載 Windows 安裝程式（MSI）</a> · <a href="../dist/DeepFantasy-0.0.1-debug.apk?raw=true">下載 Android 測試版（APK）</a></strong> · <a href="../dist/SHA256SUMS.txt">SHA-256</a></p>

<p align="center"><img src="../docs/assets/create.png" alt="創建故事界面" width="800" /></p>

## 主要功能

- **四種世界來源**：AI 隨機創作、上傳 TXT/Markdown、自寫背景、使用已保存的世界，都在創建故事的開始界面。
- **有來龍去脈的世界**：生成生活背景、歷史、規則與代價、群體關系和可以采取行動的開場。每次創作都會重新抽取靈感，近期世界和草稿只在本機用於檢查重複。
- **世界與角色分開創建**：玩家可以自己編寫，也可以用 AI 隨機生成姓名、經歷、在場緣由和性格，修改后確認。同一個世界可以搭配不同角色多次開局。
- **單人及局域網多人**：最多四人共享世界，各自獲得可見的劇情；所有已入席玩家確認角色后由房主開場。
- **適合連續閱讀**：滾動查看前文、加載更早的劇情、專注閱讀，以及字號、行距、界面密度設置。
- **模型與數據可控**：連接兼容的云端服務、聚合網關或本機模型，驗證連接、查看已記錄用量，并管理本地世界與存檔。
- **回放與導出**：終局后可導出本人有權閱讀的 TXT、Markdown、HTML、DOCX、PDF、JSONL；離線緩存可導出 TXT/Markdown。

## 安裝與開局

1. 從上方下載適合裝置的安裝檔，對照 SHA-256 清單核對檔案。Windows 使用者請按兩下 MSI，Android 使用者請在手機上開啟測試版 APK，依照系統提示安裝。
2. 打開「控制面板 → 模型連接」，選擇提供商，核對 API 類型、基礎地址與模型 ID，填寫需要的 API Key，然后驗證。驗證會發送一條測試輸入。模型需要支持 JSON 輸出，多人競爭判定還使用工具調用。
3. 點擊「創建故事」，選擇故事語言、世界來源、人數和可選的行動時限。
4. 在準備頁閱讀共同背景，填寫角色或點擊「AI 隨機生成角色」，修改草稿并確認。多人時復制邀請給同一局域網內的朋友，所有已入席玩家準備好后由房主開始。
5. 提交角色打算嘗試的行動，或選擇「猶豫一瞬」讓場景繼續發展。以后可從書架繼續。

**AI 創作和續寫需要連接模型。發布包不再包含離線 AI 回復生成器。** 首次開啟時會顯示四步操作引導，也能在控制面板重新查看。AI 隨機創作可單選故事類型和氛圍，兩項預設皆為隨機。生成後可以編輯標題、背景和開場，也可以依相同偏好重新生成。

## 世界生成與提示詞

世界可在創建故事時使用，也可在「世界館」獨立生成、保存、歸檔和復用。TXT/Markdown 使用系統文件選擇器，導入后先檢查正文并填寫標題。當前背景上限為 UTF-8 編碼的 12 KB，暫不解析 PDF、EPUB 或長篇小說。

中文背景要求約 1000–1600 字，至少 800 字，覆蓋時代、地理、日常生活、規則、群體訴求、歷史變化與可到達地點；另寫約 300–500 字的開場。英文等按詞分隔的語言要求約 700–1000 詞并校驗最低篇幅，日語和韓語采用字數目標。生成失敗會顯示錯誤，不會回退到預寫文本。實際文學質量仍取決于所用模型。

| 用途 | 具體位置 |
| --- | --- |
| 世界提示詞、隨機維度與校驗 | [RandomStories.kt](../domain/src/main/kotlin/story/domain/RandomStories.kt) |
| 多語言世界、角色和續寫提示詞 | [prompts](../domain/src/main/resources/prompts) |
| 角色提示詞與請求組裝 | [Stories.kt](../domain/src/main/kotlin/story/domain/Stories.kt) |
| 續寫要求 | [多語言提示詞](../domain/src/main/resources/prompts)中的 `NARRATE` |
| 獨立請求標記、近期世界避重 | [WorldGeneration.kt](../host/src/main/kotlin/story/runtime/WorldGeneration.kt) |
| 界面翻譯 | [i18n](../domain/src/main/resources/i18n) |

## 多語言

支持簡體中文、英語、繁體中文、日語、韓語、西班牙語、土耳其語、俄語、法語和德語，本版不加入越南語。界面語言和故事語言分別設置；切換界面不會重寫已有世界或存檔。專有名詞、提供商名稱和導入原文保留原樣。歡迎母語使用者參與[翻譯校訂](../CONTRIBUTING.md#translations)。

## 模型、存檔與升級

云端配置會把世界素材、角色、當前行動、獲準讀取的歷史和主持信息發送給所選提供商。局域網玩家加入前會看到模型處理范圍。Windows 憑據通過 DPAPI 保存，Android 使用 Keystore。修改默認模型只影響新故事，已有故事保留創建時的連接。

升級時關閉應用并保留數據目錄，再安裝新 MSI。語言升級會遷移現有數據。舊版離線樣例故事可以繼續閱讀，但不再獲得樣例續寫：連接模型后，使用保存的世界重新開局。僅重新安裝不會把舊房間改綁到新模型，也不需要為了重復生成而刪除存檔目錄。

## 構建與驗證

需要 JDK 21；Android 還需要 SDK Platform 35、Build Tools 35.0.0 和已接受的許可；Windows MSI 打包需要 PATH 中的 WiX 3。工程使用 Gradle 8.13、Kotlin 2.2.20、Compose Multiplatform 1.9.1。

```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
.\verify-build.ps1 -LaunchDesktop
```

腳本優先使用 `.tools` 中已準備的工具；其他機器設置 `JAVA_HOME`、`ANDROID_HOME` 和 WiX，首次解析依賴需要聯網。開發運行使用 `gradlew.bat :desktopApp:run`，主機回歸測試使用 `gradlew.bat :host:test`。模擬模型只存在于測試源碼。

Android debug APK 供試裝。正式簽名需要發布者提供 `DEEPFANTASY_KEYSTORE`、`DEEPFANTASY_STORE_PASSWORD`、`DEEPFANTASY_KEY_ALIAS`、`DEEPFANTASY_KEY_PASSWORD`；否則 release APK 未簽名。Windows MSI 當前未作 Authenticode 簽名。

## 工程與當前邊界

`contracts` 管理協議與數據庫定義，`domain` 管理世界、角色和提示詞，`host` 管理隊列、輪次、可見性和局域網，`client` 管理緩存與共用界面，`desktopApp` / `androidApp` 負責平臺集成。

應用仍在持續開發。局域網自動發現、Android 后臺主持、跨設備主持交接、中途加入、AI 代行、通用物品與生死狀態推演、完整恢復包仍需完善；長篇、多語言模型質量及混合設備多人游玩還需擴大驗證。詳見[技術架構與實現](../docs/zh-CN/ARCHITECTURE.zh-CN.md)、[開發與驗收范圍](../docs/zh-CN/DEVELOPMENT.zh-CN.md)、[版本記錄](../CHANGELOG.md)和[貢獻指南](../CONTRIBUTING.md)。
