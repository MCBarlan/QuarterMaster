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
2. Add 650 points from the overview. Advance the turn, leave the app, and resume. Check the score and current turn.
3. Undo the score change and open Activity to see both entries.
4. Finish the session, select a winner, and open it from History. Start a rematch to check that the names carry over and the scores reset.
5. Start a Catan session, take cards from the supply, and trade resources between two seats. Verify that each player's total resource count updates and a transfer the sender cannot cover leaves both seats unchanged.

Visibility settings are stored in saved Games for future hosted play. Shared-phone play gives the scorekeeper access to all player values.
