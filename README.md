# QuarterMaster

QuarterMaster is a native Android companion for tabletop games. This development build supports shared-phone play and a local multiplayer preview.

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

## Two-phone multiplayer smoke test

1. Connect both phones to the same private Wi-Fi network or turn on a phone hotspot and connect the guest to it. Internet access is optional.
2. On the host, create a Monopoly session, enable **Host a local game**, and enter one name per seat. The lobby shows the host address and six-digit join code.
3. On the guest, tap **Join local game**, select the game under **Nearby games**, then enter the six-digit access code and name. If the game does not appear, tap **Enter host address manually**. In the host lobby, tap the request and assign an existing seat. Unassigned seats are host-managed.
4. Change the guest's Money with a preset or custom amount and verify the host sees the change. When it is the guest's turn, advance from the guest phone.
5. From the guest's **Offers**, create a new offer to the host-managed seat. Enter a negative Money amount to request rent. Accept it on the host's overview and check that both balances update.
6. Close and reopen the guest and use **Reconnect to last game**. The same phone should recover its seat. Close the host app, check that the guest pauses editing, then reopen and resume the session on the host.
7. For a three-phone Catan check, assign two phones and keep a third seat host-managed. Confirm guests see their own resource breakdown and others' total card count, then trade resources between the guest phones.

The preview advertises the game name on the local network. The access code stays on the host screen until a player enters it. Use a trusted local network because traffic is unencrypted. QR joining, automatic hotspot setup, and moving a seat to a different phone are future work.
