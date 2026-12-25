# Known issues and review findings

This records the issues found in the high-level codebase review after the Intrigue and Seaside second-edition commit (`9e46511`). It is a working list, not a claim that the rest of the implementation is verified.

## 1. Release blocker: end-of-turn choices can soft-lock a game

**Affected:** `core/Game.java` (`endTurn`), `core/RulesEngine.java` (`endTurn`, trigger windows), `Treasury` in `assets/cards.json`.

`Game.endTurn` calls `engine.endTurn(id)` and then immediately checks for game end and starts the next turn. `RulesEngine.endTurn` can suspend with a pending choice when a `turnEnd` trigger asks the player to choose — `Treasury` does this when the player did not buy a Victory card.

When that happens:

1. `engine.endTurn(id)` leaves a pending `Treasury` choice and has not finished cleanup.
2. `Game.endTurn` calls `engine.nextTurn(...)`, which throws `Resolution is busy or failed`.
3. The player can resolve the `Treasury` choice via `Game.choose`, which runs cleanup and clears `active`, but `Game.choose` does not resume the interrupted end-turn transition.
4. Every later command fails with `It is not your turn`.

**Reproduction:** start a two-player game, place a `Treasury` in the active player's play area, and call `Game.endTurn(active)`. The call throws; after submitting the pending `Treasury` choice, `active == 0` and the game is stuck.

**Suggested fix:** make turn completion resumable. After `engine.endTurn`, only check game end and start the next turn once the engine is no longer busy; resume that step after any end-of-turn choice is submitted in `Game.choose`.

## 2. Intrigue and Seaside handler correctness gaps

`core/ExpansionEffects.java` implements all expansion cards at a first pass, but several handlers do not match the second-edition card texts.

| Card / area | Issue |
|---|---|
| **Swindler** | `swindlerAttack` calls `attacker.gain(...)` for the replacement card. The replacement must be gained by the attacked player. |
| **Trading Post** | Always gains a Silver, even with zero or one card in hand. It should require trashing exactly two cards; if fewer are available, trash what is possible and gain nothing. |
| **Steward** | The "trash 2 cards" option calls `discard(...)`, moving cards to the discard pile instead of trashing them. |
| **Lurker** | The gain-from-trash branch offers every card in the trash, not only Action cards. |
| **Sailor** | The reaction plays the Sailor itself again from play instead of playing the gained Duration card. The next-turn effect calls `durationDiscard`, which discards instead of optionally trashing, and the once-this-turn reaction remains available on later turns while Sailor is held in play. |
| **Corsair** | The once-per-turn tracking token stores `targetTurn - previousToken`, so the check can allow multiple Silver/Gold trashings in one turn. Corsair also never creates an `attack` event, so Moat/reaction timing does not apply to it. |
| **Blockade** | Only gains a card, sets it aside, and returns it. The key ongoing effect — other players who gain a copy of the set-aside card on their turn gain a Curse — is missing, and the catalog definition has no `gain` trigger for it. |
| **Monkey** | The trigger remains active through the following turn because the held Duration card stays in `PLAY` after its delayed effect resolves. It should stop applying at the start of the owner's next turn. |
| **Tide Pools / Sea Witch** | `durationDiscard` uses `optional = true`, so the player may discard zero cards. "Discard 2 cards" is mandatory (up to the number of cards in hand). |
| **Diplomat reaction** | The reaction's "discard 3 cards" is optional in the current discard helper; it must discard three if able. |
| **Upgrade** | Crashes with `IndexOutOfBoundsException` if there is no card in hand to trash after drawing. |
| **Smugglers** | Adds one choice option per gained card without deduplicating; if the right-hand player gained two copies of the same card last turn, `RulesEngine.choose` throws on duplicate option IDs. |
| **Outpost** | Checks `playedActions(actor) == 1`, which only works if Outpost is the very first Action played; the card's condition is about playing Outpost for the first time this turn. |
| **Gain helper** | `ExpansionEffects.gainChoice` accepts a `destination` argument but ignores it and always gains to `DISCARD`. This is a latent bug for future callers. |

The expansion tests in `tests/ExpansionTest.java` cover only Bridge, Pawn, Caravan, Haven, Island, Tactician, and Treasure Map behavior, plus ID-presence checks for a handful of cards. Most of the table above is untested.

## 3. Duration and trigger lifetime semantics are too coarse

Duration cards are kept in play by `delay(..., hold = true)`, and are only removed during a later cleanup. There is no distinction between:

- a card being physically held in play, and
- its "until your next turn" trigger/effect being active.

As a result, triggers on held cards such as Monkey, Sailor, and Corsair can remain active during the owner's next turn. Start-of-turn Duration effects also resolve in fixed insertion order rather than letting the player choose the order, which matters for interactions such as Tide Pools and Wharf.

**Suggested direction:** track the active lifetime of each Duration effect explicitly and have trigger scanning ignore held cards whose effect window has ended; expose an ordering decision or documented deterministic order for simultaneous start-of-turn effects.

## 4. Action-play tracking gap

`RulesEngine.Context.play` (used for repeated plays such as Throne Room and Vassal) does not increment `actionsPlayed`. Effects that count Actions played this turn, such as Conspirator and Outpost, can therefore be wrong after a repeated play. Confirm the desired counting semantics and update both direct and repeated plays consistently, with tests.

## 5. Documentation drift

- `docs/effects.md` still ends with "This is a base-game implementation. It does not include expansion cards..." even though the catalog now contains 86 cards.
- Its list of valid physical zones omits `islandMat` and `nativeMat`, which were added to `RulesEngine.Zone`.
- `EffectPrimitives.zone()` has no mappings for those mat zones; they are currently accessible only from Java handlers.
- Some older advanced-engine resources (`supplies`, `insight`, `renown`) remain in `EffectPrimitives` even though Dominion cards do not use them.

## 6. Test and build coverage gaps

- JVM tests pass and Android sources compile against `android-35`, but a full `:app:assembleDebug` build and on-device LAN test have not been run in this environment.
- Expansion coverage is thin: no per-card tests for most Intrigue/Seaside cards, no tests for attack/reaction interactions with new Attack cards, and no end-to-end `Game` or `RoomServer` tests using expansion cards.
- The Treasury end-of-turn soft-lock is not covered by a regression test.

## 7. Prototype-level network limitations (already documented in README)

- No reconnect/resume, host migration, authentication, or encryption.
- `RoomServer` broadcasts with blocking writes while holding the room lock; a stalled client can delay others.
- Reveal records are drained and not transmitted to clients, so public reveal information (for example Bandit or Bureaucrat reveals) is not shown in snapshots.

## Recommended priority

1. Fix the resumable end-of-turn path and add a Treasury regression test.
2. Fix the high-impact card bugs in section 2 and add focused per-card tests.
3. Rework Duration trigger/effect lifetimes and add start-of-turn ordering tests.
4. Update `docs/effects.md` and run the full Gradle APK build plus device testing.
