# Card data and effect engine

## Data layout

The Android app reads `app/src/main/assets/cards.json`. Cards have stable local IDs, names, costs, types, setup copy counts, a display description, and a short ordered `play` list. Optional `triggers` and `score` are for the advanced rules engine.

The bundled catalog contains the Dominion base game plus **Intrigue 2nd Edition** and **Seaside 2nd Edition**: 7 Base cards, 26 base Kingdom cards, 26 Intrigue Kingdom cards, and 27 Seaside Kingdom cards (86 total). Each game uses the 7 Base piles and 10 randomly chosen Kingdom piles from the combined catalog; all cards are playable through `core/Game` and the LAN protocol. The catalog limit is 128 cards and the copy-count heuristic accepts the combined set.

A generic card definition looks like this (the example is original and is not in the bundled catalog):

```json
{
  "id": "moonlit-ritual",
  "name": "Moonlit Ritual",
  "cost": 4,
  "types": ["relic", "duration"],
  "marketCopies": 4,
  "description": "Gain 1 coin now and draw 2 on your next turn.",
  "play": [
    { "effect": "bonus", "coins": 1 },
    { "effect": "delay", "turns": 1, "hold": true,
      "effects": [{ "effect": "draw", "count": 2 }] }
  ]
}
```

JSON is data; a Java handler is responsible for actual game logic. Card-specific behavior is composed from the primitives in Java and registered by name, rather than adding a JSON expression language. The bundled Dominion catalog uses both the `bonus` handler and Dominion-specific handlers below.

## Built-in play effect handlers

| Effect | Parameters and semantics |
|---|---|
| bonus | cards, supplies, insight, renown, coins, actions, buys; omitted fields zero; cards drawn first |
| draw | count: draw up to count, reshuffling discard if necessary |
| move | from, to, count, optional, type, minCost, maxCost, notId; player selects eligible cards; for deck source inspect only look cards |
| moveSelf | from, to; move the source card if it remains in that zone |
| gain | type, minCost, maxCost, notId, destination, optional; id may specify an exact available pile |
| gainFromTrash | type, minCost, maxCost, notId, destination, optional; retain physical identity |
| returnToSupply | from, type, minCost, maxCost, notId, optional; return a selected instance to its existing supply pile |
| inspect | count, public; inspect top cards without moving them |
| reveal | from, count, type, minCost, maxCost, notId, optional; public reveal |
| revealUntil | type, minCost, maxCost, notId, matches, limit, public, matchTo, otherTo; reveal until enough matching cards or exhaustion; route exact revealed instances |
| reorder | count, public, to; select a permutation of inspected cards |
| inspectAndReorder | look, maxDiscard; inspect, optionally discard, and reorder rest |
| playAgain | from, type, minCost, maxCost, notId, times, optional; play one physical card one or more times |
| repeat | times, effects; resolve a short effect sequence repeatedly |
| attack | effects; create a distinct attack window for each opponent |
| eachPlayer | includeSelf, effects; visit players in seat order |
| cancelAttack | no parameters; valid only in a before-attack reaction |
| delay | turns, hold, effects; resolve on a future own turn and optionally retain source in play |
| setAsideUntil | from, count, type, minCost, maxCost, notId, optional, turns, destination, hold; track exact instances until their return |
| modifyCost | type, delta, allPlayers; effective cost floored at zero until end of turn |
| extraTurn | handSize; enqueue a turn without changing normal seat order |
| token | name, amount; player-owned counter |
| pileToken | id, name, amount; supply pile counter |
| spendToken | name, max, resource, per; choose how many tokens to spend |
| discardForBonus | type, optional, reward; discard one eligible card then apply fixed reward |
| trashForGain | type, gainType, costIncrease, exactCost, optional, destination; snapshot cost, trash, then select gain |
| countBonus | zone, type, minCost, maxCost, notId, resource, per, distinct, divisor; owned is a virtual aggregate zone |
| typeThresholdBonus | zone, type, count, met, unmet; compare a count with threshold and apply fixed bonus |
| choose | options (label/effects), min, max; select distinct options in order |

Valid physical zones: hand, deck, discard, play, setAside, islandMat, nativeMat, trash. The deck is represented with top at the end; deckTop and deckBottom specify movement placement. Selection counts are clamped to availability; if a rule needs to prohibit a choice on shortfall, implement that eligibility in its Java handler.

Additional Java-only composition primitives on `RulesEngine.Context`: private or public reveal, exact-instance selection, selectCards for a visible candidate list, ordered selection, moveAll, transfer between players, callback continuation, access to the event source/target, scoped context for another player, pile filters and token lookup/setting, card attachments for Duration cards such as Blockade, and turn metadata (serial, previous player, and action-play counts). Register named custom handlers via `RulesEngine.register`.

## Dominion base game, Intrigue, and Seaside second-edition handlers

`core/DominionEffects.java` and `core/ExpansionEffects.java` register the card-specific handlers used by the bundled catalog. The rest of the cards are expressed directly in JSON with `bonus`, `gain`, `move`, `attack`, `eachPlayer`, `delay`, `trashForGain`, `playAgain`, and score handlers. Expansion-specific Java handlers cover Intrigue choices/attacks/reactions and Seaside Duration, mat, reaction, and pending-effect cards; held Duration sources are deactivated for triggers at the start of their owner's next turn while remaining in play for that turn's Clean-up.

| Handler | Card behavior |
|---|---|
| merchant | Merchant: +1 card, +1 action |
| merchantSilver | Triggered after playing Silver: the first Silver each turn gives +1 coin per Merchant in the player's play area |
| cellar | Choose any number of cards in hand, discard them, then draw that many |
| vassal | Reveal and discard the top card of the deck; if it is an Action, the player may play it |
| moneylender | May trash a Copper from hand; if trashed, +3 coins |
| poacher | Discard one card per empty Supply pile (up to the number of cards in hand) |
| discardDownTo | Militia attack: discard down to the configured hand size |
| bureaucratAttack | Bureaucrat attack: choose and reveal a Victory card from hand and put it on top of the deck, or reveal a hand with no Victory cards |
| banditAttack | Bandit attack: reveal the top 2 cards, trash a revealed non-Copper Treasure (choosing if needed), and discard the rest |
| library | Draw until 7 cards in hand; each Action drawn may be set aside and is discarded after drawing finishes |
| sentry | Look at the top 2 cards; trash any, discard any, then order the rest on top |
| revealSelf | Reveal the trigger's source card (used by Moat's reaction) |

Merchant timing is tracked with a per-player turn token so only the first Silver played each turn triggers the bonus. Moat uses an optional `attack`/`before` trigger in hand with `revealSelf` and `cancelAttack`.

## Events, choices and scoring

A card may have triggers with event (play, gain, buy, trash, discard, attack, turnStart, turnEnd), timing (before/after), zone, scope (self or any), optional, effects. Scope defaults to self for card events and any for attack/turn events. Before-event triggers resolve before the event's effect body; after triggers resolve after it. Buy reserves a card and spends resources, then resolves its event and gain; gain before handles the period before placement. Attack reactions cancel only the target's own attack. The choice queue serializes resolution, checks player, choice ID, option identities, uniqueness and bounds, and resumes after acceptance.

End-game scoring supports fixed, pointsPerOwned, pointsPerDistinctName, and pointsPerToken handlers, along with additive renown and the player's vp token count. Score handlers are registered separately and must be pure. Physical instances are counted once across owned zones, not in global trash.

## Current integration and boundaries

- `core/Game.java` uses the advanced kernel as the authoritative Dominion state. It installs the bundled 86-card catalog, sets up 7 Base piles plus 10 random Kingdom piles with player-count-adjusted Victory/Curse/Copper counts, enforces Action then Buy phases (Treasures only before buying; Actions not playable in the Buy phase), resolves all card effects and choices, and scores with the catalog's `score` handlers. Base, Intrigue, and Seaside attacks, reactions, choices, and Duration effects are driven by JSON specs and the Java handlers.
- LAN clients negotiate protocol `WAYFARER/3` and the catalog SHA-256 fingerprint before joining. Snapshots include supply piles with remaining counts, turn resources, phase (`ACTION`/`BUY`), whether a purchase has been made, a `busy` flag for pending choices, played cards, and only the viewer's own hand and pending choice. The `CHOOSE` action carries revision, choice ID, and selected option IDs. Clients receive personalized state after every accepted action; invalid/stale actions receive an error and fresh state.
- `RulesEngine` validates all catalog handler names, including nested `effects`, `choose` option effects, `met`/`unmet`, and `reward` specs, and validates score handler names. Reveal records exist in the kernel and are covered by tests, but the current wire state does not transmit them; `Game` drains them after each action so memory stays bounded. Public reveals and private look information are therefore not yet shown to clients beyond the choices they drive.
- `Game` resumes end-of-turn processing after a pending `turnEnd` choice (for example Treasury): it does not advance the turn or check the end condition until the engine finishes cleaning up. Start-of-turn Duration effects can suspend for private choices and resume before the next normal action.
- Multiple start-of-turn Duration effects ask the active player for their resolution order. Repeated Action plays (Throne Room, Vassal, Sailor, and similar) count as Actions played for Conspirator-style checks. End-of-turn gained-card history is snapshotted for Smugglers-style cards.
- Tests: `tests/RulesTest.java` covers kernel primitives, attacks/reactions, choice authorization, cost changes, triggers, tokens, scoring, reveals, ordered deck moves, trash recovery, repeated plays, reveal-until, delayed returns, extra turns, and custom handlers. `tests/DominionTest.java` covers catalog validation and base-game card behavior. `tests/ExpansionTest.java` covers Intrigue and Seaside card handlers, reactions, attacks, Duration ordering/expiry, mandatory discards, and the Treasury turn-end resumption flow. `tests/SmokeTest.java` covers a real TCP two-player game through game end, four-player capacity/disconnect handling, and a deterministic TCP `CHOOSE`/busy/private-choice flow.

Run `tests/run.ps1` with JDK 17 (or `tests/run.sh` on Linux/macOS).
