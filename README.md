# QuarterMaster

QuarterMaster is a native Android companion for tabletop games. This development build covers shared-phone play. Hosted multiplayer remains part of the v0.1 scope.

## Build

Open this directory as a Gradle project in Android Studio with JDK 17, Android SDK Platform 35, and Build Tools 35.0.0. Use Gradle 8.10.2 if building from the command line.

```powershell
gradle :app:assembleDebug
```

The debug APK goes to `app/build/outputs/apk/debug/app-debug.apk` and supports Android 8.0 and newer.

## Shared-phone smoke test

1. Create a Game from Farkle, save it, and start a session with two names.
2. Check that the current player is highlighted. In Quick adjustments below the player list, enter a custom amount of 650. Advance the turn and check that the highlight and adjustment target move to the next player. Tap a player name to view details.
3. Leave the app and resume. Check the score and current turn.
4. Undo the score change and open Activity to see both entries.
5. Finish the session, select a winner, and open it from History. Start a rematch to check that the names carry over and the scores reset.
6. Start a Catan session, take cards from the supply, and trade resources between two seats. Verify that each player's total resource count updates and a transfer the sender cannot cover leaves both seats unchanged.

To enable Quick adjustments on a Game's overview, turn on turn tracking and choose a Quick adjustments counter in Game setup.

The editable Farkle starter enables final rounds. In an older saved Game, enable turn tracking, set a score target on a counter, choose that counter under **Final round counter**, and start a new session. At the end of the turn that reaches the target, every other player gets a turn. A player who beats the leader starts a fresh final round. The app suggests the winner when all remaining turns are used.

Visibility settings are stored in saved Games for future hosted play. Shared-phone play gives the scorekeeper access to all player values.
