# DeepFantasy model prompt index

[Simplified Chinese](../zh-CN/PROMPTS.zh-CN.md) · **English**

[Technical architecture](ARCHITECTURE.en.md) · [Development and acceptance](DEVELOPMENT.en.md)

The host chooses the language the model uses under “Create a story → Story language”. New stories default to the story language setting in Settings. Inside a room, all players share the room's story language, and each player can set an interface language independently.

For example, a host using the Simplified Chinese interface who chooses a French story sends French world-generation instructions, creative preferences, random inspiration and turn instructions to the model. Player input, imported material, existing story text and proper names keep their original form. The system instructions tell the model to keep writing in French even when it meets material in another language. JSON field names, tool names and stage identifiers keep the spelling fixed by the protocol.

## Editing prompts

Every language file is in the [prompts directory](../../domain/src/main/resources/prompts/) and uses UTF-8. Each line holds one key and one piece of text, separated by a tab. Use `\n` inside the text for a line break. A row in the table below has the same key in every language file.

[Simplified Chinese](../../domain/src/main/resources/prompts/zh-CN.tsv) · [English](../../domain/src/main/resources/prompts/en.tsv) · [Traditional Chinese](../../domain/src/main/resources/prompts/zh-TW.tsv) · [Japanese](../../domain/src/main/resources/prompts/ja-JP.tsv) · [Korean](../../domain/src/main/resources/prompts/ko-KR.tsv) · [Spanish](../../domain/src/main/resources/prompts/es-ES.tsv) · [Turkish](../../domain/src/main/resources/prompts/tr-TR.tsv) · [Russian](../../domain/src/main/resources/prompts/ru-RU.tsv) · [French](../../domain/src/main/resources/prompts/fr-FR.tsv) · [German](../../domain/src/main/resources/prompts/de-DE.tsv)

| Key | Content | Where it is used |
| --- | --- | --- |
| `RANDOM_SETUP` | Requirements for generating the world title, setting and opening | `queueWorldDraft` in [WorldGeneration.kt](../../host/src/main/kotlin/story/runtime/WorldGeneration.kt). For the older entry point see `room.randomCreate` in [Gateway.kt](../../host/src/main/kotlin/story/runtime/Gateway.kt) |
| `WORLD_PREFERENCES` | Explains the story type, mood, extra ideas and the priority of preferences | `compilePrompt` in [Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt) appends it when a generation request includes preferences |
| `FOCUS_1` to `FOCUS_12`, `CATALYST_1` to `CATALYST_8` | One creative focus and one inciting event are drawn each time. Player preferences win when they conflict | `randomStorySeeds` in [RandomStories.kt](../../domain/src/main/kotlin/story/domain/RandomStories.kt) |
| `CHARACTER_GENERATE` | May take over a person in the world or create someone new. Avoids names already confirmed in the same room and the player's own recent random drafts | `character.prepare` in [Gateway.kt](../../host/src/main/kotlin/story/runtime/Gateway.kt) |
| `PLAYER_IDENTITY` | Character viewpoint rules shared by review, narration and epilogues. A person with the same name inherits the experiences and relationships in the world and opening | `compilePrompt` in [Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt) and `withWorldIdentity` in [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) |
| `REVIEW` | Decides whether an intent is valid, and uses `mode` to separate action, speech, thought, being lost for words and mixed input | `action.submit` in [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) |
| `PLAN` | Identifies players who compete with each other | `maybeLock` in [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) |
| `RESOLVE`, `DRAW_TOOL` | Multiplayer conflict resolution and the description of the draw tool | `applyResult` in [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) and `StoryModel.call` in [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) |
| `HESITATION`, `WAIT` | Actions the system fills in when a player hesitates, times out or waits | `ready` in [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) |
| `GRANTED`, `MISSED` | Multiplayer contest results, passed to narration as `current.outcome` | `commitTurn` in [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt). The legacy dock script has its own outcome text |
| `NARRATE` | Continues the story from the player's action, the resolution and the known story | `commitTurn` in [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) |
| `EPILOGUE` | Writes the epilogue from the facts the character has learned | `seal` in [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) |

## Regenerating with the same preferences

[AiWorldEditor.kt](../../client/src/sharedUi/kotlin/story/ui/AiWorldEditor.kt) uses the story language, type, mood and extra ideas that belong to the current preview. Edits the player makes to the preview title, setting and opening are not passed to the next generation. To keep a particular detail, write it under “Extra ideas”.

- [WorldGeneration.kt](../../host/src/main/kotlin/story/runtime/WorldGeneration.kt) reads, locally, the inspiration drawn by the same player's last 5 jobs in the same story language, and draws a different `storySeeds.focus` and `storySeeds.catalyst`. The new request contains no earlier worlds, drafts or conversation history.
- After generation, [WorldGeneration.kt](../../host/src/main/kotlin/story/runtime/WorldGeneration.kt) compares the result locally with that player's last 24 published world versions and 24 completed world drafts. A setting that is identical after ignoring case, whitespace and punctuation is rejected. When both are at least 200 characters long, a Dice similarity of 0.70 over consecutive 5-character spans also triggers a retry. This recognizes textual similarity only.
- [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) strips `avoidRecent` from older jobs before sending. When the content is a duplicate, the job and its preferences are kept and a new inspiration and request ID are used. Each job makes at most 3 attempts including the first call. Retries may also incur model charges.

## Character identity and player input

Hand-written and AI-generated characters share the same viewpoint rules once confirmed. `current.actor` is the character ID in the room, and `current.card.name` is the person the player is playing. `worldMention` in [CharacterCreation.kt](../../domain/src/main/kotlin/story/domain/CharacterCreation.kt) cuts a short passage from the opening or world setting around the name and passes it as `current.worldMention` to help the model with point of view. The excerpt may be omitted because of the context budget. Name matching does not recognize aliases. If a name is ambiguous, state the identity clearly in the character background.

Each round reuses the existing review call. `maybeLock` in [Rounds.kt](../../host/src/main/kotlin/story/runtime/Rounds.kt) reads the review result of the input finally chosen in the round. `commitTurn` in [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) then assembles narration for each player separately.

| Review mode | Input example | How narration handles it |
| --- | --- | --- |
| `SILENCE` | I don't know how to begin | Carried by a pause. The original line is not passed to narration. System waits and hesitation take this branch too |
| `THOUGHT` | I suspect she received the letter long ago | The thought is passed only in this player's own narration as `current.privateThought`. Like silence, it does not compete |
| `SPEECH` | I say: “I don't know how to begin.” | Keeps the words that were clearly spoken |
| `ACTION` | I unfold the letter | Keeps the attempt. The situation and the resolution decide the outcome |
| `MIXED` | Not knowing how to begin, I hand her the letter | Keeps the whole line and asks the model to separate feelings, actions and speech |
| `AUTO` | The context is unclear, or an older model returns only `pass` | Keeps the original text. Narration reads it in context |

## How the story language reaches the model

1. [NewStory.kt](../../client/src/sharedUi/kotlin/story/ui/NewStory.kt) and [AiWorldEditor.kt](../../client/src/sharedUi/kotlin/story/ui/AiWorldEditor.kt) save drafts, start generation and read previews by story language. `prompt` in [WorldPreferences.kt](../../domain/src/main/kotlin/story/domain/WorldPreferences.kt) renders the type and mood in the story language. The Simplified Chinese and English options are in the enum. The other translations are in the [i18n directory](../../domain/src/main/resources/i18n/).
2. `worldGenerationInput` in [WorldGeneration.kt](../../host/src/main/kotlin/story/runtime/WorldGeneration.kt) combines the preferences, fresh inspiration and request ID. `randomWorldSpec` in [RandomStories.kt](../../domain/src/main/kotlin/story/domain/RandomStories.kt) validates the format and length. The world-generation version is marked by `RANDOM_SETUP_PROMPT_VERSION`.
3. `confirmWorld` in [Library.kt](../../client/src/main/kotlin/story/client/Library.kt) uses the world's `contentLanguage` as the room's `storyLanguage`. `create` in [Engine.kt](../../host/src/main/kotlin/story/runtime/Engine.kt) checks that the two match. Jobs inside a room take the value from `room.story_language`.
4. [Languages.kt](../../domain/src/main/kotlin/story/domain/Languages.kt) reads the instruction by language and task key. [Stories.kt](../../domain/src/main/kotlin/story/domain/Stories.kt) combines the task instruction, the preferences when they apply, and `storyLanguageInstruction` into the system message. `Prompt.messages` assembles the world material, the granted history and the current input.
5. `enqueue` in [Jobs.kt](../../host/src/main/kotlin/story/runtime/Jobs.kt) stores `model_job.prompt_locale`, `output_language`, `prompt_ver` and `input_json`. A retry after a network failure reuses the original job snapshot. When the world setting is a duplicate, the inspiration is replaced as described above. Solo mode handles `PLAN` and `RESOLVE` locally.
6. [Models.kt](../../host/src/main/kotlin/story/agent/Models.kt) builds the request for the model's API and sets the JSON output format and length limit. The connection test in Settings uses an English `REVIEW` sample of its own. See [Library.kt](../../client/src/main/kotlin/story/client/Library.kt).

[ReleaseWorldTest.kt](../../host/src/test/kotlin/story/runtime/ReleaseWorldTest.kt) checks instruction and inspiration coverage in all ten languages. `frenchRoomKeepsHostLanguageAcrossMultilingualTurns` in [StoryTest.kt](../../host/src/test/kotlin/story/runtime/StoryTest.kt) checks the model jobs produced after a French room receives actions in several languages.
