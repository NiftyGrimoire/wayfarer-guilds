# Known issues and review follow-up

This records the high-level review findings after commit `9e46511` and the fixes made in the follow-up pass.

## Review findings addressed

### 1. End-of-turn choices no longer stall the game

`Game.endTurn` now tracks a pending end-of-turn transition. If `RulesEngine.endTurn` suspends for a `turnEnd` choice (such as Treasury asking whether to top-deck itself), `Game` waits for that choice to resolve before checking the game-end condition and starting the next turn. `Game.choose` resumes the transition once the engine is idle.

Regression coverage is in `tests/ExpansionTest.java` (`treasuryEndTurnChoiceDoesNotStall`), including a follow-up turn after the choice is resolved.

### 2. Intrigue and Seaside card corrections

The expansion handlers were corrected for the following cards and interactions:

- **Swindler**: the replacement card now goes to the attacked player, not the attacker.
- **Trading Post**: only gains Silver when exactly two cards were trashed; with one card it trashes that card and gains nothing.
- **Steward**: the "trash 2 cards" option now trashes the cards instead of discarding them.
- **Lurker**: the gain-from-trash branch only offers Action cards.
- **Sailor**: its reaction plays the gained Duration card instead of replaying the Sailor; the play allowance is cumulative per Sailor played that turn and resets each turn; the next-turn effect gives +2 coins and optionally trashes a card.
- **Corsair**: now creates a proper attack window for Moat/reactions, protects Moated players, and trashes at most the first Silver or Gold per targeted player per turn across multiple Corsairs.
- **Blockade**: now creates an attack window for Moat, tracks the exact card attached to each Blockade copy, cursing other players who gain a matching copy on their own turn, with a guard against recursive Curse triggers; the card returns on the owner's next turn.
- **Monkey**: held Duration sources are deactivated for triggers at the start of their owner's next turn, so the "until your next turn" trigger no longer remains active during that turn.
- **Tide Pools / Sea Witch**: next-turn "discard 2 cards" is mandatory up to the cards available.
- **Diplomat**: its reaction offers a yes/no reveal choice only from a hand of five or more cards, then draws two and mandatorily discards three.
- **Upgrade**: safely does nothing if no card is available to trash after drawing.
- **Smugglers**: deduplicates repeated card names in the "last turn gained" list and now snapshots gains at the end of the player's turn for correct timing.
- **Outpost**: checks first Outpost played this turn and that the previous turn was not the player's own extra turn; it works after other Actions and does not chain from its own extra turn.
- **`gainChoice` helper**: now respects its destination argument instead of always discarding.

Additional correctness fixes made during the pass:

- **Secret Passage**: puts a chosen card at any chosen depth in the deck (top, bottom, or a counted position), with the position selected through a game choice.
- **Replace**: opens its Attack reaction window before resolving its card choices, puts Action/Treasure replacements onto the deck, and only gives Curses to opponents affected by the attack.
- **Pirate**: its reaction only prompts on Treasure gains and offers to play Pirate from hand before scheduling the next-turn Treasure gain.
- **Mill**: requires discarding two cards (via a yes/no choice) before granting +2 coins, and does not pay with fewer than two cards.
- **Mining Village**: does not try to trash itself again when replayed from play after already being trashed.

### 3. Duration and trigger lifetime semantics

- Held Duration cards no longer keep "until your next turn" triggers active through the owner's next turn.
- Multiple start-of-turn Duration effects present the active player with a resolution-order choice; effects and their follow-up choices resume in the selected order.
- Hold-only Duration bookkeeping (Outpost) is removed at the correct start-of-turn boundary without creating a spurious ordering choice.
- Active effect ordering tests cover Wharf and Tide Pools together, plus mandatory Tide Pools/Sea Witch discards.

### 4. Action-play tracking

Repeated Action plays through `playAgain`/`Context.play` (Throne Room, Vassal, Sailor, etc.) now increment the action-play count in the same place as direct plays. Tests cover Throne Room replaying Conspirator.

### 5. Documentation and tests

- `docs/effects.md` now documents the mat zones, expansion handler scope, turn-end resumption, Duration ordering/lifetime, and the updated test suite.
- `tests/ExpansionTest.java` now covers the review fixes and additional card interactions.
- JVM tests (`RulesTest`, `DominionTest`, `ExpansionTest`, `SmokeTest`) pass, and Android sources compile against SDK 35.

## Remaining known limitations

These are not failures of the reviewed fixes; they are prototype boundaries or work not performed in this pass:

- **LAN prototype limitations** (already noted in README): no reconnect/resume, host migration, authentication, encryption, or persistence.
- **Blocking broadcasts**: `RoomServer` still writes snapshots synchronously while holding the room lock, so a stalled client can delay other players.
- **Reveal information**: reveal records are not included in wire snapshots yet; choices driven by reveals work, but public/private reveal text and looked-at cards are not displayed from snapshots.
- **End-to-end build/device verification**: a full Gradle debug APK build and multi-device Wi-Fi test should still be run in an environment with Android Gradle dependencies and physical devices.
- **Broader rules audit**: the catalog and review issues are addressed, but the full 86-card interaction matrix (including unusual combinations such as repeated Island/Blockade/Duration plays through Throne Room and every attack/reaction sequence) has not been exhaustively audited. Future card or rule work should add focused regression tests as interactions are found.
