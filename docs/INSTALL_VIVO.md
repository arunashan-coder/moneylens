# Installing and validating RupeeThread on the vivo X Fold5

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

The X Fold5 launched in India on Android 15 with Funtouch OS 15; later updates may have moved it to Android 16 / OriginOS. Menu names below are taken from vivo's published guidance and the dontkillmyapp.com vivo page and **may differ slightly on your software version**. Check yours under Settings → System update and tell me if a menu name does not match.

## 1. Get the APK
1. On GitHub, open the RupeeThread repository → **Actions** → newest green **Build RupeeThread APK** run.
2. Under **Artifacts**, download `RupeeThread-apk-N`. It is a zip; open it on the phone (Files app) to get `RupeeThread-N.apk`.

## 2. Install
**India note:** Google Play Protect's enhanced fraud protection blocks installing SMS-reading apps opened from Files, a browser or a messaging app ("App blocked to protect your device"). Install from a laptop over USB instead: enable Developer options and USB debugging, then `adb install -r RupeeThread-N.apk` (use `-r` for updates so data is kept). Play Protect stays on.

1. Tap the APK. If asked, allow your browser or Files app to "Install unknown apps" for this one install. You can switch that permission off again afterwards; you do not need to relax any global security setting.
2. If Google Play Protect asks to scan the app, allow the scan. It may say the app is unrecognised because it is not from the Play Store. Choose to install anyway only if the file came from your own repository.

## 3. Allow SMS access (Android 15 restricted settings)
Android 15 greys out SMS permission for apps installed outside the Play Store until you allow it once.
1. Open RupeeThread. On the SMS step tap **Allow SMS access**. If the dialog does not appear or SMS is greyed out:
2. Tap **Open App info** (or Settings → Apps → RupeeThread).
3. Tap the **⋮** menu at the top right → **Allow restricted settings** → confirm with fingerprint or PIN.
4. Permissions → **SMS** → **Allow**.
5. Return to RupeeThread and tap **I've done it, check again**.

## 4. Keep background capture reliable (vivo)
1. Settings → Apps → RupeeThread → **Battery** → choose **Unrestricted** (wording may be "Allow background activity").
2. Settings → Battery → **High background power consumption** (or "Background power consumption management") → allow RupeeThread, if listed.
3. If an **Auto-start** option exists for RupeeThread, turn it on.
4. Open Recents, and lock the RupeeThread card (pull it down, or ⋮ → Lock) so clean-ups do not close it.

## 5. First historical import
On the "Read past messages" step choose a period (start with 6 months), tap **Start import**. Progress shows messages read and transactions found. You can leave the screen; it continues and resumes if interrupted. When done, a summary shows what was imported, linked, skipped and not understood.

## 6. Acceptance checklist (please run and note results)
| # | Test | How | Pass when |
|---|---|---|---|
| 1 | SMS permission | Settings → Sync health | Read and Receive both "OK" |
| 2 | Historical import | Import 6 months | Count looks right; spot-check 10 transactions against your bank app |
| 3 | Real-time capture, app open | Make a small UPI payment (e.g. ₹1 to yourself or a shop) | Appears within a few seconds; notification shown |
| 4 | Screen off | Lock phone, wait 5 min, make a payment, wait 1 min, unlock | Transaction already present before you open the app (check "Last SMS detected") |
| 5 | Removed from Recents | Swipe RupeeThread away, make a payment | Present on reopening; Sync health shows "via receiver" or recovered by reconciliation |
| 6 | Overnight | Leave phone overnight; check morning alerts | All captured; any recovered ones appear in Sync health log |
| 7 | Reboot | Restart phone, make a payment before opening the app | Captured, or recovered on first open |
| 8 | Force stop | App info → Force stop, make a payment, then open app | Recovered on opening (Android blocks real-time while force-stopped) |
| 9 | Duplicates | Check the HDFC home-loan EMI day | Same-amount pair is flagged in Review centre, not silently merged |
| 10 | Card bill | Pay a credit card bill | Shown under "Card bills paid", not in spending |
| 11 | Fold/unfold | Unfold on Transactions, select one, fold | No crash; state kept; split pane when unfolded |
| 12 | Upgrade | Install the next build over this one | Data still there |

## 7. Updating to a new version
Install the newer APK over the existing app. **Do not uninstall first**: uninstalling deletes the encrypted data. Updates only install over each other when both are signed with the same release key (see README, repository secrets). Debug test builds cannot be upgraded by release builds.

## Troubleshooting
| Symptom | Fix |
|---|---|
| SMS option greyed out | Step 3 (Allow restricted settings) |
| Transactions only appear after opening the app | Step 4; check Sync health for "Battery: unrestricted" and "Background activity allowed" |
| A bank's messages are not recognised | Review centre → Not understood. Send me an anonymised copy (replace digits and names) so a parser can be added |
| Totals look too high | Review centre → Duplicates; check transfers to own accounts and set your name in Settings → People |
| "App not installed" when updating | The new APK is signed with a different key (e.g. debug vs release). Export data, then decide whether to reinstall |

## 8. Version 8 security acceptance tests (run on the Fold5)
| # | Test | Pass when |
|---|---|---|
| 13 | Upgrade: export JSON in v7, then `adb install -r RupeeThread-<build>.apk` | Security setup appears; after setup all transactions, corrections and rules are present |
| 14 | Unlock with fingerprint/face | Opens; Security Centre shows "App lock: Verified" |
| 15 | Cancel the prompt | Stays locked; nothing visible behind the lock screen |
| 16 | Wrong finger 5 times (lockout) | Stays locked; screen lock / PIN offered |
| 17 | Turn screen off and on, reopen | Locked again immediately |
| 18 | Leave the app for longer than the timeout | Locked; shorter absence stays unlocked |
| 19 | Swipe away from Recents, reopen | Locked (new process) |
| 20 | Fold and unfold while unlocked | Stays unlocked (same process); content not visible in Recents thumbnail |
| 21 | Add a new fingerprint in Android settings, reopen | Asks for screen lock / PIN, not fingerprint; then fingerprint works again |
| 22 | Create app PIN; enter wrong PIN 6 times | Waits are enforced (30 s, then doubling) |
| 23 | Receive a bank SMS while RupeeThread is locked | Recorded (visible after unlocking); notification says only "New transaction recorded" |
| 24 | Widget | Shows ₹ •••• unless enabled in Security Centre |
| 25 | Screenshot attempt inside RupeeThread | Blocked |
| 26 | Create encrypted backup; Verify it | Both report success |
| 27 | Restore that backup (optionally on a second phone) | Preview correct; data identical afterwards |
| 28 | Export for analysis | Requires authentication and the "not encrypted" acknowledgement; SMS text and references absent unless chosen |
| 29 | Security Centre | No red items; database encryption "Verified"; key storage shows what the phone reports |

## 9. V11 acceptance tests (Android 16 target, run on the Fold5)
| # | Test | Pass when |
|---|---|---|
| 30 | Install 0.11.15 over 0.8.10 with `adb install -r` | No security setup repeat needed; data intact; app still locked on open |
| 31 | Unfold while RupeeThread is open (inner screen) and rotate to landscape | Layout fills the screen with the side navigation; no crash; stays unlocked |
| 32 | Swipe back from a detail screen (predictive back) | Goes back one screen; the back preview animation shows |
| 33 | Enter the wrong app PIN 5 times, then change the phone's date forward a day | Still locked out until the wait ends |
| 34 | Restore a backup | Preview mentions the safety copy; afterwards Security Centre offers "Save latest safety copy…" |
| 35 | Fresh install (on a spare phone or after uninstalling, with a backup made first!) | The SMS disclosure screen appears before Android's permission prompt |
