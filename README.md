# Wayfarer Guilds — LAN Dominion deck-builder

A native Android multiplayer prototype implementing the **Dominion base game, Intrigue 2nd Edition, and Seaside 2nd Edition** over local Wi-Fi, together with a reusable pure-Java rules kernel. This is an unofficial fan project, not affiliated with or endorsed by Rio Grande Games. No third-party artwork is included.

## Open and run

- Install Android Studio, JDK 17 (for Gradle), and Android SDK Platform 35.
- Open this project directory in Android Studio and sync Gradle (Android Gradle Plugin 8.7.3, compatible with Gradle 8.9).
- Choose a connected Android device and select **Run**. Minimum Android version: 8.0 (API 26).
- To build from a terminal with JDK 17: `./gradlew :app:assembleDebug` on Linux/macOS, or `.\gradlew.bat :app:assembleDebug` on Windows. The APK will appear at `app/build/outputs/apk/debug/app-debug.apk`.
- The bundled Gradle 8.9 wrapper verifies the official distribution checksum. Set the Gradle JDK to JDK 17 in Android Studio if the bundled IDE runtime is too new for Gradle 8.9.

## Play over LAN

1. Install the same build on 2–4 Android phones or tablets.
2. Connect all devices to the same Wi-Fi or hotspot; no internet server or account is needed.
3. On one device, enter a name and tap **Host a game**.
4. Other devices select **Join a game** and tap the discovered room. If discovery fails, enter the exact address and port from the host lobby.
5. The host starts once at least two players are connected.

Some guest networks isolate clients and block local connections; try a private network or hotspot. Keep the host app open. Leaving mid-game ends the session. The prototype is for trusted private LANs, not internet exposure: there is no authentication for guests, encryption, persistence, reconnection, or host migration yet.

## Play two players on one phone

1. On the home screen, tap **Two players on this phone**.
2. Enter names for both players and tap **Start local game**.
3. Pass the phone whenever the pass screen names the other player. This happens between turns and whenever an opponent needs to resolve a reaction or attack choice.
4. Each player's hand is rendered only after they confirm they have the phone; the pass screen never shows a hand or supply choice from the previous viewer.

Local hotseat mode uses the same authoritative `Game` rules and catalog as LAN play, without sockets, discovery, or a server.

## Rules and cards

`app/src/main/assets/cards.json` contains the **86 cards from the Dominion base game, Intrigue 2nd Edition, and Seaside 2nd Edition**:

- 7 Base cards: Copper, Silver, Gold, Estate, Duchy, Province, Curse.
- 26 Kingdom cards: Artisan, Bandit, Bureaucrat, Cellar, Chapel, Council Room, Festival, Gardens, Harbinger, Laboratory, Library, Market, Merchant, Militia, Mine, Moat, Moneylender, Poacher, Remodel, Sentry, Smithy, Throne Room, Vassal, Village, Witch, Workshop.
- 26 Intrigue 2nd Edition Kingdom cards.
- 27 Seaside 2nd Edition Kingdom cards, including Duration cards.

Each game uses the 7 Base supply piles and 10 randomly selected Kingdom piles from the combined catalog. Setup follows the second edition rulebooks:

- Every player starts with 7 Coppers and 3 Estates, shuffles, and draws 5 cards.
- Treasure piles use all remaining copies: Copper `60 - 7 × players`, Silver 40, Gold 30.
- Estate, Duchy, and Province have 8 copies each in a 2-player game and 12 copies each with 3–4 players. Kingdom piles have 10 copies, except Victory Kingdom cards (Gardens), which use the same 8/12 count as other Victory piles.
- Curse has 10 copies with 2 players, 20 with 3, and 30 with 4.

On your turn you start with 1 Action, 1 Buy, and 0 Coins:

1. **Action phase:** play Action cards while you have Actions. Playing an Action consumes one Action; card bonuses can add Actions, cards, Buys, and Coins.
2. **Buy phase:** starts when you play your first Treasure or buy directly. Play any number of Treasures, then buy cards from the Supply. Once you buy a card you cannot play more Treasures that turn, and entering the Buy phase ends your ability to play Actions.
3. **Clean-up:** discard your hand and cards in play, then draw 5 cards.

Card effects, Attack reactions (Moat), Kingdom choices (Cellar, Chapel, Workshop, Remodel, Mine, Library, Sentry, Throne Room, Bandit, Bureaucrat, Militia, Poacher, Vassal, Moneylender, Artisan, and others), and end-game scoring (including Gardens) are resolved by the shared kernel in `core/`. The game ends after clean-up if the Province pile is empty or any three Supply piles are empty. The player with the most victory points wins; ties are broken by fewest turns taken, and remaining ties are shared.

## Architecture

- `core/Card.java` — immutable card definitions; `CardCatalog` reads the bundled compact JSON catalog, validates structure, and produces a SHA-256 fingerprint.
- `core/Game.java` — authoritative Dominion session policy (lobby, setup, supply, turn phases, legal actions, scoring, end condition, and player-specific views). No Android dependencies.
- `core/RulesEngine.java` — pure-Java effect kernel: physical card instances, zones, triggers, attacks/reactions, resumable private choices, cost modification, delayed effects, tokens, turn history, and scoring. `core/EffectPrimitives.java` provides data-driven handlers; `core/DominionEffects.java` and `core/ExpansionEffects.java` implement base, Intrigue, and Seaside behavior.
- `net/Wire.java` — versioned (`WAYFARER/3`), bounded, explicitly encoded protocol (no Java object deserialization). Snapshots contain the supply piles, turn phase, resources, and a player's own hand and pending choice.
- `net/RoomServer.java` — local TCP server, room lifecycle, validation, private snapshots, stale-action rejection, and choice submission.
- `net/RoomClient.java` — TCP connection and asynchronous state/action transport.
- `MainActivity.java` — native menus, NSD room discovery/registration, lobby, supply, hand, scoreboard, phase hints, choice panels, manual IP connection, and the local two-player hotseat flow with pass-the-phone privacy screens.

The server is authoritative. Clients send commands with a state revision and the server sends a personalized snapshot to each player. An opponent's hand contents, draw-pile order, and private choices are never included in a player's view. While another player has a pending choice, the active player's snapshot is marked busy and its controls are disabled until the choice resolves.

## Tests

Run `./tests/run.sh` on Linux/macOS or `powershell -ExecutionPolicy Bypass -File tests/run.ps1` on Windows with JDK 17 on `PATH`. Tests require no Android dependencies:

- `tests/RulesTest.java` — kernel behavior: attacks and reactions, choice authorization, cost changes, gains and buy triggers, tokens, scoring, reveal visibility, ordered deck moves, trash recovery, repeated plays, reveal-until, delayed returns, extra turns, and custom handlers.
- `tests/DominionTest.java` — catalog checks and base-game behavior: Merchant/Silver timing, Harbinger, Cellar, Moat/Witch, Workshop, Remodel, Mine, Library, Sentry, Bandit, Bureaucrat, Militia, Throne Room, Vassal, Moneylender, Chapel, Artisan, Council Room, Poacher, and Gardens.
- `tests/ExpansionTest.java` — Intrigue and Seaside handlers, reactions, attack/Moat timing, Duration ordering and expiry, mandatory discards, and the Treasury turn-end resumption flow.
- `tests/SmokeTest.java` — real TCP two-player game loop, room capacity, disconnects, turn validation, stale commands, purchases, scoring and finish, plus a deterministic custom-catalog room exercising the `CHOOSE` command and busy/private choice snapshots.

All Android Java sources compile against Android SDK Platform 35. A full APK build and physical Android device testing (NSD discovery, layout, and Wi-Fi/hotspot behavior) still need to be run in an environment with the Android Gradle dependencies available.

## Known limitations and next steps

- Build the debug APK and test on two or more physical Android devices.
- Add resumable sessions, host migration, reconnection, optional room PINs, and stronger transport security if needed.
- Reveal records are resolved inside the kernel but are not yet transmitted to clients; public reveal information (for example Bandit's top two cards or Bureaucrat's revealed hand) and private look information are currently omitted from snapshots.
- The host broadcasts snapshots with blocking socket writes while holding the room lock; a stalled client can delay other players. A per-peer outbound queue would isolate slow connections.
- Add match history and optional animation/card art.

See [known issues and review findings](docs/known-issues.md) for the current prioritized correctness follow-ups.

See [effect and catalog reference](docs/effects.md) for the card JSON format, effect handlers, and kernel integration details.
