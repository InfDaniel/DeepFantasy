# Known issues

The first public source version is a work in progress. The following issues were reproduced against the 0.1.14 internal development build and have not yet been fixed for 0.0.1.

- After a model review fails repeatedly, a player's submitted action can be replaced with hesitation and the story can proceed.
- An invalid model result received while a room is paused can remain cached and cause repeated continuation failures.
- Large combined multiplayer inputs can exceed the context budget and leave a turn stuck.
- A timed round can continue processing after an ending is proposed and sealed.
- A player's spoken dialogue is not consistently included in another player's narration, even when both characters are present.
- A failed timed submission can prevent a corrected submission, and a pending revision can be bypassed when another player hesitates.
- A long world and long previous scene can leave the next narration without the previous scene.
- A model response with a JSON null text field can be published as the literal text `null`.

Replay state when switching rooms may also show the previous room's content during loading or after a load error. This was identified by code inspection and still needs an interface reproduction.

The model response and networking scenarios above were tested with a simulated model and temporary databases. Real provider behavior and mixed-device multiplayer need further testing.
