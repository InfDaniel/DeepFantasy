# Contributing to DeepFantasy

Please make a focused change with a reproducible example and validation. Avoid including API keys, personal saves or unrelated user data in reports.

## Report a problem

Include the app version, platform, interface/story language, provider and API type (without credentials), expected behavior and steps to reproduce. For repeated worlds, state whether the room originated in an older offline sample build. A screenshot and the displayed error code help.

## Development

Build prerequisites and commands are in [README](README.md#build-and-verify). Use temporary data for tests. Test models belong under `host/src/test`; release model code must never fall back to authored responses.

For world generation, validate the final output as well as the prompt. Preserve player ownership and private viewpoints when changing character or story jobs. Keep database migrations transactional and add a migration regression whenever stored data changes.

## Translations

Interface catalogs are UTF-8 TSV files under `domain/src/main/resources/i18n`. The left column is the English key; the right column is the localized text. Keep placeholders such as `{count}`, `{round}` and `{stage}` unchanged. Chinese and English source strings are in shared UI code. Localized generation prompts are under `domain/src/main/resources/prompts`; keep JSON field names unchanged and align length requirements with `RandomStories.kt`.

Update the corresponding document under `READMEs`, then check a narrow window and long translated labels. The release verification includes French and German creation-screen renders. Review meaning and natural phrasing as well as missing keys. Existing story text is user content and should not be silently translated when the interface language changes.

## Verification

Run `:host:test` for domain/runtime changes and compile both platform clients for shared UI changes. Use `verify-build.ps1 -LaunchDesktop` after packaging. External model tests are opt-in; never assume a user's configured credentials authorize sending test content.
