<p align="center"><img src="../docs/assets/icon.png" width="80" alt="DeepFantasy" /></p>
<h1 align="center">DeepFantasy</h1>
<p align="center"><strong>世界を創り、その中の誰かになり、物語の続きを見つけよう。</strong></p>

<p align="center"><a href="../README.md">English</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文</a> · <a href="README.ja-JP.md">日本語</a> · <a href="README.ko-KR.md">한국어</a> · <a href="README.es-ES.md">Español</a> · <a href="README.tr-TR.md">Türkçe</a> · <a href="README.ru-RU.md">Русский</a> · <a href="README.fr-FR.md">Français</a> · <a href="README.de-DE.md">Deutsch</a></p>

<p align="center"><strong>0.0.1 · Windows x64 · Android 12+ · 10 languages</strong></p>

<p align="center"><strong><a href="../dist/DeepFantasy-0.0.1.msi?raw=true">Windows 版をダウンロード（MSI）</a> · <a href="../dist/DeepFantasy-0.0.1-debug.apk?raw=true">Android テスト版（APK）</a></strong> · <a href="../dist/SHA256SUMS.txt">SHA-256</a></p>

<p align="center"><a href="../README.md#build-and-verify">ソースからビルド</a> · <a href="../docs/KNOWN_ISSUES.md">既知の問題</a></p>

<p align="center"><img src="../docs/assets/create.png" alt="DeepFantasy" width="800" /></p>


<p align="center">DeepFantasy は Windows と Android 向けの AI 対話型物語ワークスペースです。日常、歴史冒険、未来、自分だけの世界を舞台にできます。世界は共通ですが、キャラクターは各プレイヤーが別々に作成します。</p>

## 主な機能

- 開始画面に AI 創作、TXT/Markdown の読み込み、自分で書く、保存済み世界の4つの入口。
- 日常、歴史、規則、集団の利害、行動できる導入を備えた世界。毎回新しい着想を選び、過去の世界や下書きとの重複は端末内でのみ確認します。
- 名前、経歴、現場にいる理由と性格を持つ編集可能なキャラクター。自作と AI ランダム生成に対応。
- ソロ、または同じ LAN 上で最大4人。個別の視点を保ち、全員がキャラクターを確定してから開始。
- 過去の文章のスクロール、集中読書、文字サイズと行間、ライブラリ、閲覧権限のある文章の書き出し。

## 始め方

1. 上部のリンクから Windows 用 MSI または Android テスト版 APK をダウンロードします。SHA-256 を確認し、ファイルを開いてインストールします。
2. 設定 → モデル接続で提供元、API 種別、URL、モデル ID を設定し、必要なキーを入力して検証します。検証はテスト入力を1件送信します。JSON 出力と、多人競合時のツール呼び出しが必要です。
3. 新しい物語を開き、言語、世界の入手方法、人数、必要に応じて行動時間を選びます。
4. 背景を読み、キャラクターを自作または AI で生成して確定します。同じ LAN の友達を招待し、参加者全員が準備できたらホストが開始します。
5. 行動を書いたり少しためらったりして場面を進めます。後でライブラリから再開できます。

## 世界・言語・データ


AI 創作と続きの生成には接続済みモデルが必要です。配布版にオフライン回答生成器は含まれません。初回起動時には4ステップのガイドが表示されます。ジャンルと雰囲気は任意で選べます。生成後にタイトル、背景、導入を編集したり、同じ条件で再生成したりできます。


日本語の世界背景は約1200～1800字、導入は別に作成します。背景は UTF-8 で12 KBまで。PDF/EPUB の読み込みには未対応です。目標はプレイヤーが決めます。品質はモデルによって異なり、失敗時に用意済み文章へ置き換えることはありません。


表示言語と物語言語は独立しています。簡体字・繁体字中国語、英語、日本語、韓国語、スペイン語、トルコ語、ロシア語、フランス語、ドイツ語に対応します。表示言語を変えても保存済み文章は再翻訳されません。


保存データは端末内にあります。クラウドモデルには必要な世界、人物、行動、閲覧可能な履歴が送られ、参加者は入室前に範囲を確認できます。認証情報は Windows の DPAPI、Android の Keystore で保護します。既定モデルの変更は新規物語に適用されます。


## 更新とビルド


アプリを閉じ、データフォルダーを残して新しい MSI をインストールします。移行は既存世界を保持します。旧オフラインサンプルは読めますが、AI で続けるにはモデルを接続して保存した世界で新規物語を始めてください。重複対策のために保存データを消す必要はありません。


JDK 21、MSI 用の WiX 3、Android SDK Platform 35 と Build Tools 35.0.0 が必要です。JAVA_HOME と ANDROID_HOME を設定します。.tools の準備済みツールも利用できます。初回依存取得にはネット接続が必要です。debug APK は試用向け、release APK は発行者の署名が必要です。MSI は現在 Authenticode 未署名です。


## 開発状況


開発は継続中です。LAN 自動検出、Android バックグラウンドホスト、ホスト交代、途中参加、AI プレイヤー、完全復元は改善が必要です。長期・多言語・異機種でのゲームには追加検証が必要です。翻訳校正と開発への参加を歓迎します。


```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
.\verify-build.ps1 -LaunchDesktop
```

[README — build & architecture](../README.md#build-and-verify) · [CONTRIBUTING](../CONTRIBUTING.md) · [CHANGELOG](../CHANGELOG.md)

[World prompts](../domain/src/main/kotlin/story/domain/RandomStories.kt) · [Localized prompts](../domain/src/main/resources/prompts) · [Interface catalogs](../domain/src/main/resources/i18n)
