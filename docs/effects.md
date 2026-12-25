# Card data and effect engine

## Data layout

The Android app reads `app/src/main/assets/cards.json`. Cards have stable local IDs, names, costs, types, setup copy counts, a display description, and a short ordered `play` list. Optional `triggers` and `score` are for the advanced rules engine.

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

This example is original, and can be loaded by the advanced kernel. It is not in the active rotating-market catalog, which uses immediate bonuses and fixed scoring. JSON is data; a Java handler is responsible for actual game logic. Card-specific behavior should be composed from the primitives in Java and registered by name, rather than adding a JSON expression language.

## Built-in play effect handlers

| Effect | Parameters and semantics |
|---|---|
| bonus | cards, supplies, insight (legacy engine resource, unused by the current game), renown, coins, actions, buys; omitted fields zero; cards drawn first |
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

Valid physical zones: hand, deck, discard, play, setAside, trash. The deck is represented with top at the end; deckTop and deckBottom specify movement placement. Selection counts are clamped to availability; if a rule needs to prohibit a choice on shortfall, implement that eligibility in its Java handler.

Additional Java-only composition primitives on `RulesEngine.Context`: private or public reveal, exact-instance selection, selectCards for a visible candidate list, ordered selection, moveAll, transfer between players, callback continuation, access to the event source/target, scoped context for another player, pile filters and counter lookup. Register named custom handlers via `RulesEngine.register`.

## Events, choices and scoring

A card may have triggers with event (play, gain, buy, trash, discard, attack, turnStart, turnEnd), timing (before/after), zone, scope (self or any), optional, effects. Scope defaults to self for card events and any for attack/turn events. Before-event triggers resolve before the event's effect body; after triggers resolve after it. Buy reserves a card and spends resources, then resolves its event and gain; gain before handles the period before placement. Attack reactions cancel only the target's own attack. The choice queue serializes resolution, checks player, choice ID, option identities, uniqueness and bounds, and resumes after acceptance.

End-game scoring supports fixed, pointsPerOwned, pointsPerDistinctName, and pointsPerToken handlers, along with additive renown and the player's vp token count. Score handlers are registered separately and must be pure. Physical instances are counted once across owned zones, not in global trash.

## Current integration and boundaries

- The Android/LAN game uses the compact bundled catalog with immediate bonuses and fixed scoring. Insight is not used by the active card catalog or turn/scoring policy; direct renown bonuses still apply immediately, but only Guild Chronicler awards them in the active catalog (with the same supply as the other guild cards). Holdings provide the main victory points; the expedition ends after ten rounds regardless of renown. Clients negotiate protocol WAYFARER/5 and the catalog SHA-256 fingerprint before joining. Snapshots encode stable card IDs, effective pile costs, remaining supply, turn budget, and each recipient’s hand and choice state. A separate score-visibility flag allows negative totals without indicating a hidden score.
- Affliction cards are non-playable score cards. Their setup stock is capped by the catalog’s marketCopies and ten copies per opponent. Blight uses the existing fixed score handler with points: -1; targeted gain effects can reference its ID.
- Solo practice uses PracticeSession to dispatch the same commands directly to a one-seat Game; it needs no socket transport. The normal LAN two-player minimum is unchanged.
- The advanced kernel is a pure Java module with an authoritative in-memory state, resumable choices, explicit reveal audiences and event hooks. Game now delegates to it. The choice panel sends a choice ID, selected option IDs (in selection order), and revision; Game and RulesEngine validate the owner and selection. Other players only receive the choosing player ID. Reveal records are filtered by viewer, and the latest reveal batch is included in the recipient’s snapshot.
- This is a broad toolbox for future original or user-designed card rules, not a card-by-card compatibility certification for any published game. Specific timing, replacement effects, unusual cost/turn restrictions, interactions, and exact ruleset policies need to be installed and tested as Java handlers. The existing compact card loader validates structure and IDs; the advanced engine validates handler names, and handlers check parameter types when executed.
- JVM tests cover the integrated expedition, holding scores, and private ordered choices over TCP. The active catalog still has only simple immediate bonuses and fixed scoring; advanced choices are tested with an original inspection fixture. GitHub Actions builds and verifies the debug APK. Actual Android layout and device LAN tests remain open.

Run `tests/run.ps1` with JDK 17 (or `tests/run.sh` on Linux/macOS). The rule tests cover attack/reaction windows, choice authorization, temporary cost changes, gains and buy triggers, tokens, scoring, private reveal, ordered deck moves, trash recovery, repeated plays, reveal-until and delayed return, additional turns, and custom handlers.
