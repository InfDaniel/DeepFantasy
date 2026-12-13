# DeepFantasy 模型提示词索引

**简体中文** · [English](../en/PROMPTS.en.md)

[技术架构与实现](ARCHITECTURE.zh-CN.md) · [开发与验收](DEVELOPMENT.zh-CN.md)

房主在「创建故事 → 故事语言」选择模型使用的语言。新故事默认采用控制面板中的故事语言设置。进入房间后，所有玩家共用房间的故事语言，每位玩家可以独立设置界面语言。

例如，房主使用简体中文界面并选择法语故事，模型会收到法语的世界生成指令、创作偏好、随机灵感和后续回合指令。玩家输入、导入资料、既有剧情与专名保留原文。系统指令要求模型即使遇到其他语言的材料也继续用法语创作。JSON 字段名、工具名和阶段标识沿用协议规定的拼写。

## 修改提示词

每个语言文件都在 [prompts 目录](../../domain/src/main/resources/prompts/)，使用 UTF-8 编码。一行对应一个键和一段文案，以制表符分隔。文案内用 `\n` 表示换行。下表的同一行在所有语言文件中使用相同的键。

[简体中文](../../domain/src/main/resources/prompts/zh-CN.tsv) · [英语](../../domain/src/main/resources/prompts/en.tsv) · [繁体中文](../../domain/src/main/resources/prompts/zh-TW.tsv) · [日语](../../domain/src/main/resources/prompts/ja-JP.tsv) · [韩语](../../domain/src/main/resources/prompts/ko-KR.tsv) · [西班牙语](../../domain/src/main/resources/prompts/es-ES.tsv) · [土耳其语](../../domain/src/main/resources/prompts/tr-TR.tsv) · [俄语](../../domain/src/main/resources/prompts/ru-RU.tsv) · [法语](../../domain/src/main/resources/prompts/fr-FR.tsv) · [德语](../../domain/src/main/resources/prompts/de-DE.tsv)

| 键 | 内容 | 触发位置 |
| --- | --- | --- |
| `RANDOM_SETUP` | 世界标题、背景和开场的生成要求 | [WorldGeneration.kt](../../host/src/main/kotlin/story/runtime/WorldGeneration.kt) 的 `queueWorldDraft`，旧接口见 [Gateway.kt](../../host/src/main/kotlin/story/runtime/Gateway.kt) 的 `room.randomCreate` |
| `WORLD_PREFERENCES` | 解释故事类型、氛围、补充想法和偏好优先级 | [Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt) 的 `compilePrompt` 在生成请求包含偏好时追加 |
| `FOCUS_1` 至 `FOCUS_12`、`CATALYST_1` 至 `CATALYST_8` | 每次抽取一个创作视角和一个事件起因，和玩家偏好冲突时以偏好为准 | [RandomStories.kt](../../domain/src/main/kotlin/story/domain/RandomStories.kt) 的 `randomStorySeeds` |
| `CHARACTER_GENERATE` | 可接手世界中的人物或创作新人物，避开同房间已确认的姓名和本人最近的随机草稿 | [Gateway.kt](../../host/src/main/kotlin/story/runtime/Gateway.kt) 的 `character.prepare` |
| `PLAYER_IDENTITY` | 审核、续写和尾声共用的角色视角规则。同名人物承接世界和开场中的经历与关系 | [Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt) 的 `compilePrompt` 和 [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) 的 `withWorldIdentity` |
| `REVIEW` | 判断意图是否有效，并用 `mode` 区分动作、台词、心理活动、语塞和混合输入 | [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) 的 `action.submit` |
| `PLAN` | 识别互相竞争的玩家 | [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) 的 `maybeLock` |
| `RESOLVE`、`DRAW_TOOL` | 多人冲突裁定和抽样工具说明 | [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) 的 `applyResult` 和 [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) 的 `StoryModel.call` |
| `HESITATION`、`WAIT` | 玩家犹豫、超时或等待时由系统填写的行动 | [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) 的 `ready` |
| `GRANTED`、`MISSED` | 多人竞争结果，随 `current.outcome` 传入续写 | [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) 的 `commitTurn`，旧码头剧本另有专属结果 |
| `NARRATE` | 根据玩家行动、裁定和已知剧情续写 | [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) 的 `commitTurn` |
| `EPILOGUE` | 根据角色获知的事实生成尾声 | [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) 的 `seal` |

## 按相同偏好重新生成

[AiWorldEditor.kt](../../client/src/sharedUi/kotlin/story/ui/AiWorldEditor.kt) 使用当前预览对应的故事语言、类型、氛围和补充想法。玩家对预览标题、背景和开场的修改不会传给下一次生成。想保留某个设定，可以把它写在「补充想法」里。

- [WorldGeneration.kt](../../host/src/main/kotlin/story/runtime/WorldGeneration.kt) 在本地读取同一玩家、同一故事语言最近 5 个任务抽过的灵感，抽取不同的 `storySeeds.focus` 和 `storySeeds.catalyst`。新请求不包含往期世界、草稿或对话历史。
- 生成后在本地对比该玩家最近 24 个已发布世界版本和 24 个已完成的世界草稿。忽略大小写、空白和标点后，完全相同的背景会被拦截。双方均至少 200 字符时，连续 5 字符片段的 Dice 相似度达到 0.70 也会触发重试。这只能识别文字层面的近似。
- [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) 在发送前清理旧任务中的 `avoidRecent`。内容重复时，保留任务和偏好，换用新灵感及请求标识。每个任务含首次调用共尝试最多 3 次，重试也可能产生模型费用。

## 角色身份与玩家输入

手写和 AI 生成的角色确认后共用同一套视角规则。`current.actor` 是房间中的角色 ID，`current.card.name` 是玩家正在扮演的人物。[CharacterCreation.kt](../../domain/src/main/kotlin/story/domain/CharacterCreation.kt) 的 `worldMention` 按名字从开场或世界背景截取一小段原文，作为 `current.worldMention` 帮助模型理解人称。摘录可能因上下文预算而省略。名字匹配不识别别名，若有同名歧义，可以在角色经历中写清身份。

每轮沿用已有的审核调用。[Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) 的 `maybeLock` 读取本轮最终选中输入的审核结果。[Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) 的 `commitTurn` 再为各玩家分别组织续写。

| 审核模式 | 输入示例 | 续写如何处理 |
| --- | --- | --- |
| `SILENCE` | 我不知道该怎么开口 | 以停顿承接，不传原句给续写。系统等待和犹豫也走这一分支 |
| `THOUGHT` | 我怀疑她早就收到了信 | 只在本人续写的 `current.privateThought` 传入想法，和沉默一样不参与竞争 |
| `SPEECH` | 我说：“我不知道该怎么开口。” | 保留明确说出的台词 |
| `ACTION` | 我展开那封信 | 保留尝试，由情境和裁定决定结果 |
| `MIXED` | 我不知该怎么开口，便把信递给她 | 保留整句，提示模型区分心情、动作和台词 |
| `AUTO` | 语境不明确，或旧模型仅返回 `pass` | 保留原文，由续写结合上下文判断 |

## 故事语言如何传到模型

1. [NewStory.kt](../../client/src/sharedUi/kotlin/story/ui/NewStory.kt) 和 [AiWorldEditor.kt](../../client/src/sharedUi/kotlin/story/ui/AiWorldEditor.kt) 按故事语言保存草稿、发起生成和读取预览。[WorldPreferences.kt](../../domain/src/main/kotlin/story/domain/WorldPreferences.kt) 的 `prompt` 用故事语言转换类型和氛围。简体中文和英文选项在枚举中，其余翻译在 [i18n 目录](../../domain/src/main/resources/i18n/)。
2. [WorldGeneration.kt](../../host/src/main/kotlin/story/runtime/WorldGeneration.kt) 的 `worldGenerationInput` 组合偏好、新灵感和请求标识。[RandomStories.kt](../../domain/src/main/kotlin/story/domain/RandomStories.kt) 的 `randomWorldSpec` 校验格式和长度。世界生成版本由 `RANDOM_SETUP_PROMPT_VERSION` 标记。
3. [Library.kt](../../client/src/main/kotlin/story/client/Library.kt) 的 `confirmWorld` 将世界的 `contentLanguage` 用作房间的 `storyLanguage`。[Engine.kt](../../host/src/main/kotlin/story/runtime/Engine.kt) 的 `create` 校验二者一致。房间内的任务从 `room.story_language` 取值。
4. [Languages.kt](../../domain/src/main/kotlin/story/domain/Languages.kt) 按语言和任务键读取指令。[Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt) 将任务指令、适用的偏好和 `storyLanguageInstruction` 组合为系统消息，`Prompt.messages` 组装世界资料、授权历史和当前输入。
5. [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) 的 `enqueue` 保存 `model_job.prompt_locale`、`output_language`、`prompt_ver` 和 `input_json`。网络失败重试沿用原任务快照，世界背景重复时按上文更换灵感。单人模式在本地处理 `PLAN` 和 `RESOLVE`。
6. [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) 按模型接口构造请求，设置 JSON 输出格式与长度上限。控制面板的连接测试独立使用英语 `REVIEW` 样例，见 [Library.kt](../../client/src/main/kotlin/story/client/Library.kt)。

[ReleaseWorldTest.kt](../../host/src/test/kotlin/story/runtime/ReleaseWorldTest.kt) 检查十种语言的指令和灵感覆盖情况。[StoryTest.kt](../../host/src/test/kotlin/story/runtime/StoryTest.kt) 中的 `frenchRoomKeepsHostLanguageAcrossMultilingualTurns` 检查法语房间接收多语言行动后产生的模型任务。
