# Release notes

## 0.0.1 — Unreleased

- First public source release. Previous 0.1.x entries below describe internal development builds and do not indicate publicly released versions.
- Known issues remain in turn recovery, multiplayer synchronization and long-context handling. See the project README before using the application for extended play.

## Internal development history

## 0.1.14 — 2026-12-12

- Regenerate worlds from the selected preferences without sending recent drafts or saved worlds to the model. Rotate creative perspectives and inciting events in all ten story languages.
- Check for near-duplicate settings locally and refresh the inspiration when retrying a duplicate within the existing attempt limit.

## 0.1.13 — 2026-12-12

- Let players take the perspective of a named person in the shared world, including characters drafted by AI. Show the matching background passage during creation and prevent two players from claiming the same name.
- Distinguish speech, actions, pauses, thoughts and mixed input during the existing review call. Keep private thoughts out of conflict resolution and remove speechless reactions from dialogue input.

## 0.1.12 — 2026-12-12

- Use the host's story language for all seven model tasks, creative prompts, automatic actions and conflict results in all ten languages.
- Keep multiplayer contest results specific to the current story, with the original ferry scene reserved for legacy dock rooms.

## 0.1.11 — 2026-12-12

- Reworked random world inspiration and prompts to favor coherent premises and natural titles.
- Added an index of model prompts and their locations.

## 0.1.10 — 2026-12-12

- Added story type and mood preferences to AI world generation.
- Added editable world drafts and regeneration with the same preferences before saving a world or opening a lobby.
- Replaced preinstalled stories with a four-step first-run guide. Existing rooms created with the starter story remain readable.

## 0.1.9 — 2026-12-10

- Removed the offline AI response implementation from release artifacts; retained authored preset worlds.
- Added independent generation IDs, era/genre diversity, recent-world references, duplicate-background rejection and longer validated world descriptions.
- Made AI character creation explicit; repeated requests have independent IDs and no longer cycle a four-value variation counter.
- Consolidated AI creation, TXT/Markdown import, manual writing and saved worlds in the story creation workspace.
- Added Traditional Chinese, Japanese, Korean, Spanish, Turkish, Russian, French and German interface catalogs and localized generation prompts alongside Chinese and English.
- Added database language migrations, release-behavior regression tests, translated documentation and additional desktop layout checks.

## 0.1.8

Refined the neutral light palette, compact library and settings presentation, and multi-resolution Windows application icon.

## 0.1.7

Separated shared worlds from individual character preparation, added reusable world storage and per-player AI character drafts, and tightened multiplayer readiness checks.
