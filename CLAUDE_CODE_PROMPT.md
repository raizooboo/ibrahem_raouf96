# Prompt to paste into Claude Code (Windows CMD)

## Steps
1. Install Android Studio (it bundles the Android SDK and JDK 17) and Git.
2. In CMD:
   ```
   git clone https://github.com/raizooboo/ibrahem_raouf96.git
   cd ibrahem_raouf96
   git checkout ccr-9035e2bb-be84eu
   cd PharmaStock
   claude
   ```
3. Paste the prompt below into Claude Code.

## Prompt
```text
This folder is PharmaStock, a native Kotlin Android app (Jetpack Compose, Room, CameraX, ML Kit on-device text recognition) for pharmacy inventory. It was written without an Android SDK and has NEVER been compiled or tested.

Your job: make it build and pass its tests.
1. If the SDK is not found, create local.properties with sdk.dir pointing to my Android SDK (usually C:\Users\<me>\AppData\Local\Android\Sdk, written with escaped backslashes and colon).
2. Run `gradlew assembleDebug` and `gradlew test`. Fix every compile error and failing test (app/src/test/.../OcrParserTest.kt tests the expiry/drug-name parser). Do not delete or weaken tests to get green; fix the code.
3. Review the code against this spec and fix gaps:
   - Scan with the camera (live OCR ~3 fps) to read active ingredient, company and expiry date; user can tap candidate chips to correct, then "Use" opens a pre-filled form with quantity (default 1).
   - Batch rule: same drug + company + expiry (case/space-insensitive) = one batch, adding stock increases quantity; different company or expiry = separate batch.
   - Add, remove (+/- with 0 deleting the batch), edit (offer to combine if the edit matches another batch), delete with confirmation, merge selected batches (sum into the earliest expiry), separate/split units into a new batch with different company/expiry.
   - List sorted by expiry, search, filters for expiring within 90 days and expired, red/orange colouring.
   - Export to Excel (.xlsx) and PDF through the share sheet.
   - Runtime camera permission with a clear message if denied; works offline; no cloud, no login.
4. Do not add libraries beyond those already in app/build.gradle.kts without asking me.
5. When finished, tell me the APK path (app/build/outputs/apk/debug/app-debug.apk), how to install it on my phone (USB debugging + `adb install -r`), and list anything you could not verify, especially OCR accuracy on real boxes.
```
