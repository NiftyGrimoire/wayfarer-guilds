# Wayfarer Guilds - solo and LAN deck-building prototype

A native Android multiplayer project intended to establish reusable LAN infrastructure and a separate rules layer. This is an original fantasy game using a shared deck-building economy and its own rotating guild market and holding-based scoring. No third-party artwork is included.

## Open and run

- Install Android Studio, JDK 17 (for Gradle), and Android SDK Platform 35.
- Open this project directory in Android Studio and sync Gradle (Android Gradle Plugin 8.7.3, compatible with Gradle 8.9).
- Choose a connected Android device and select **Run**. Minimum Android version: 8.0 (API 26).
- To build from a terminal with JDK 17: `./gradlew :app:assembleDebug` on Linux/macOS, or `.\gradlew.bat :app:assembleDebug` on Windows. The APK will appear at `app/build/outputs/apk/debug/app-debug.apk`.
- The bundled Gradle 8.9 wrapper verifies the official distribution checksum. Set the Gradle JDK to JDK 17 in Android Studio if the bundled IDE runtime is too new for Gradle 8.9.

## Automatic Android builds

The [Android APK workflow](https://github.com/NiftyGrimoire/wayfarer-guilds/actions/workflows/android-build.yml) runs on every push to `main` and can also be started manually. It runs the JVM rules and TCP tests, builds the debug APK with JDK 17 and Android SDK 35, verifies its signature, and uploads a ZIP artifact containing the APK and its SHA-256 checksum. Artifacts are retained for 14 days.

To install on Android 8.0 or later:

1. Open the Actions workflow and select a successful run.
2. Under **Artifacts**, download `WayfarerGuilds-debug-<run number>`.
3. Extract the ZIP and open `WayfarerGuilds-debug.apk` on your Android device. Allow installation from the app opening it if Android prompts you.
4. For LAN multiplayer, install the same build on every participating phone.

These are local development builds, not Play Store releases. Without a persistent development key, fresh CI runners generate a new debug signature; Android may require uninstalling an earlier version before installing a different build. An optional private Actions secret named `ANDROID_DEBUG_KEYSTORE_BASE64` can hold the base64-encoded contents of a dedicated Android development keystore using the standard debug alias and password (`androiddebugkey`, `android`). Keep this signing key private, never commit it, and do not reuse a production signing key.

## Solo practice

Tap **Solo practice** on the home screen to immediately start a single-player expedition on the device. No Wi-Fi, hosting, network discovery, guest, or bot is required. The same starting deck, shared piles, rotating market, two actions/two purchases, card effects, choices, and scoring are used. The Blight pile starts with ten copies for testing. End Turn performs normal cleanup and draws the next five-card hand, then starts your next round. The normal ten-round end condition applies; the finish screen reports your final score and offers a fresh practice game. Practice is in-memory, so leaving discards the current session.

## Play over LAN

1. Install the same build on 2-4 Android phones or tablets.
2. Connect all devices to the same Wi-Fi or hotspot; no internet server or account is needed.
3. On one device, enter a name and tap **Host an expedition**.
4. Other devices select **Join an expedition** and tap the discovered room. If discovery fails, enter the exact address and port from the host lobby.
5. The host starts once at least two players are connected.

Some guest networks isolate clients and block local connections; try a private network or hotspot. Keep the host app open. Leaving mid-game ends the session. The prototype is for trusted private LANs, not internet exposure: there is no authentication for guests, encryption, persistence, reconnection, or host migration yet.

## Current game rules

- Start with six Provision Packs, two Homestead Charters, one Trail Journal and one Ridge Scout.
- A turn begins with five cards, two guild actions and two purchases. Currency cards do not cost actions; holdings and afflictions are not playable. Other cards use one action. Currency and guild effects produce coins, card draws, additional actions, purchases or deck refinement. Guild actions combine at least two simple effects; permanent currency, holding and affliction cards retain their single-purpose effects.
- The seven permanent supply piles are separate from the rotating five-offer guild market. A purchase uses one purchase and the listed coin cost, adds a card to the discard pile, and reduces stock. A guild-market purchase rotates the offer; basic piles stay in place, even if empty.
- Holdings are the primary source of victory points and occupy space in the deck without being playable, creating a tradeoff between scoring and improving the deck. Only Guild Chronicler (cost 6, the same seven-copy supply as other guild cards) provides a small direct point bonus: one renown on play. After ten rounds, the highest total of holding points plus rare renown bonuses minus affliction penalties wins. Renown does not trigger early game completion. Blight costs no coins, has no play effect, and subtracts one point per owned copy. Its supply starts with ten copies per opponent (10/20/30 in a 2/3/4-player game), and effects can grant it from the shared pile.

| Basic card | Cost | Value |
| --- | ---: | --- |
| Provision Pack | 0 | 1 coin on play |
| Guild Mark | 3 | 2 coins on play |
| Sunstone Seal | 6 | 3 coins on play |
| Homestead Charter | 2 | 1 point |
| Waystation Deed | 5 | 3 points |
| Citadel Grant | 8 | 6 points |
| Blight | 0 | −1 point |

## Architecture

- `core/Card.java` - immutable card definitions; CardCatalog reads the bundled compact JSON catalog.
- `core/PracticeSession.java` - one-seat, in-process session with the same revision-checked command dispatch as LAN play.
- `core/Game.java` - authoritative expedition policy and player-specific views; delegates physical cards, purchases, effects, choices, zones, and scoring to RulesEngine. No Android dependencies.
- `net/Wire.java` - versioned, bounded, explicitly encoded protocol (no Java object deserialization).
- `net/RoomServer.java` - local TCP server, room lifecycle, validation, private snapshots, and stale-action rejection.
- `net/RoomClient.java` - TCP connection and asynchronous state/action transport.
- `MainActivity.java` - native menus, NSD room discovery/registration, lobby, market, hand, scoreboard, and manual IP connection.

The server is authoritative. Clients send commands with a state revision and the server sends a personalized snapshot to each player. An opponent's hand contents, draw pile order, hidden market rotation, private inspection and choice options are never included in a player's view. Current total points are shown only for the viewer until game end.

## Tests

Run `./tests/run.sh` on Linux/macOS or `powershell -ExecutionPolicy Bypass -File tests/run.ps1` on Windows with a JDK. Tests require no Android dependencies. They exercise a complete offline practice game, ordered solo choices, a complete two-player game over real TCP loopback sockets and a four-player room, including room capacity, disconnects, host authorization, turns, stale commands, purchases, and game completion.

The current rules and TCP tests pass on the JVM, including the private choice protocol and score-card purchases. The Android APK workflow builds and verifies the debug APK against SDK 35; device testing is still required. Physical Android device testing is needed for NSD discovery, layout, and Wi-Fi/hotspot behavior.

## Next steps

- Build the debug APK and test on two or more physical Android devices.
- Add resumable sessions and host migration or explicit recovery.
- Test advanced card choices, reactions and durations on actual Android devices, and expand the original catalog. See [effect and catalog reference](docs/effects.md).
- Add match history, optional room PINs, and stronger transport security if needed.

## Advanced card rules foundation

The card catalog is data-driven and peers must have matching catalog fingerprints (protocol v5). The rotating-market game now runs on the pure Java RulesEngine, and the native choice panel submits ordered option IDs with the choice ID and board revision. See [docs/effects.md](docs/effects.md) for the current reference and [standalone engine and JSON reference](docs/Wayfarer%20Guilds%20Engine%20and%20Card%20JSON%20Reference.docx) for the pre-UI engine baseline.
