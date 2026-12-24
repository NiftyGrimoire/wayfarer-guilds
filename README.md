# Wayfarer Guilds — LAN deck-building prototype

A native Android multiplayer project intended to establish reusable LAN infrastructure and a separate rules layer. The included card catalog, names, and game rules are original demonstration content, not a Dominion implementation or licensed release. No third-party artwork is included.

## Open and run

- Install Android Studio, JDK 17 (for Gradle), and Android SDK Platform 35.
- Open this project directory in Android Studio and sync Gradle (Android Gradle Plugin 8.7.3, compatible with Gradle 8.9).
- Choose a connected Android device and select **Run**. Minimum Android version: 8.0 (API 26).
- To build from a terminal with JDK 17: `./gradlew :app:assembleDebug` on Linux/macOS, or `.\gradlew.bat :app:assembleDebug` on Windows. The APK will appear at `app/build/outputs/apk/debug/app-debug.apk`.
- The bundled Gradle 8.9 wrapper verifies the official distribution checksum. Set the Gradle JDK to JDK 17 in Android Studio if the bundled IDE runtime is too new for Gradle 8.9.

## Play over LAN

1. Install the same build on 2–4 Android phones or tablets.
2. Connect all devices to the same Wi-Fi or hotspot; no internet server or account is needed.
3. On one device, enter a name and tap **Host an expedition**.
4. Other devices select **Join an expedition** and tap the discovered room. If discovery fails, enter the exact address and port from the host lobby.
5. The host starts once at least two players are connected.

Some guest networks isolate clients and block local connections; try a private network or hotspot. Keep the host app open. Leaving mid-game ends the session. The prototype is for trusted private LANs, not internet exposure: there is no authentication for guests, encryption, persistence, reconnection, or host migration yet.

## Architecture

- `core/Card.java` — immutable card definitions; CardCatalog reads the bundled compact JSON catalog.
- `core/Game.java` — authoritative rules, turn checks, legal actions, deck state, and player-specific views. No Android dependencies.
- `net/Wire.java` — versioned, bounded, explicitly encoded protocol (no Java object deserialization).
- `net/RoomServer.java` — local TCP server, room lifecycle, validation, private snapshots, and stale-action rejection.
- `net/RoomClient.java` — TCP connection and asynchronous state/action transport.
- `MainActivity.java` — native menus, NSD room discovery/registration, lobby, market, hand, scoreboard, and manual IP connection.

The server is authoritative. Clients send commands with a state revision and the server sends a personalized snapshot to each player. An opponent's hand contents, draw pile order, and hidden market deck are never included in a player's view.

## Tests

Run `./tests/run.sh` on Linux/macOS or `powershell -ExecutionPolicy Bypass -File tests/run.ps1` on Windows with a JDK. Tests require no Android dependencies. They exercise a complete two-player game over real TCP loopback sockets and a four-player room, including room capacity, disconnects, host authorization, turns, stale commands, purchases, and game completion.

The JVM tests passed in both the original development workspace and on Windows with JDK 17. All Android Java sources compile against SDK Platform 35. A full APK build still requires Gradle to download dependencies; the development session encountered blocked outbound access for its Java process. Physical Android device testing is still needed for NSD discovery, layout, and Wi-Fi/hotspot behavior.

## Next steps

- Build the debug APK and test on two or more physical Android devices.
- Add resumable sessions and host migration or explicit recovery.
- Connect the advanced rule kernel and resumable choice system to LAN snapshots and the Android UI. See [effect and catalog reference](docs/effects.md).
- Add match history, optional room PINs, and stronger transport security if needed.

## Advanced card rules foundation

The card catalog is now data-driven. The original rotating-market mode remains playable, and peers must have matching catalog fingerprints (protocol v2). A pure Java advanced rules kernel provides reusable effect handlers, physical instance IDs, choice continuation, triggers and delayed effects; see [docs/effects.md](docs/effects.md) for supported operations and integration limitations.
